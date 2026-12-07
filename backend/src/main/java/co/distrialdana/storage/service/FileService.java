package co.distrialdana.storage.service;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.platform.RateLimit;
import co.distrialdana.platform.RateLimiter;
import co.distrialdana.storage.FileVersionCreated;
import co.distrialdana.storage.service.FileCategories.Category;
import co.distrialdana.storage.service.FileViews.ChangesPage;
import co.distrialdana.storage.service.FileViews.DownloadLink;
import co.distrialdana.storage.service.FileViews.FileChangeView;
import co.distrialdana.storage.service.FileViews.FileVersionView;
import co.distrialdana.storage.service.FileViews.StoredFileView;
import co.distrialdana.storage.service.FileViews.Tagged;
import co.distrialdana.storage.service.FileViews.VersionList;
import co.distrialdana.storage.service.FileViews.Viewer;

/**
 * Subir, reemplazar y entregar archivos (HU-STO-001, ADR-011).
 * <ul>
 * <li>El tipo se revisa por el contenido; el tamaño y los tipos, según la categoría.</li>
 * <li>Reemplazar crea una versión nueva y conserva la anterior (CA1); todo queda en file_change_log (CA2).</li>
 * <li>Un documento privado solo lo ve quien lo subió o los roles de su categoría; para los demás no existe (404).</li>
 * <li>El contenido se guarda dentro de la transacción: si falla, no queda el registro.</li>
 * </ul>
 */
@Service
public class FileService {

	/** Subidas por usuario (RNF-SEG-09): cubre hojas de vida y soportes, que puede subir cualquier cuenta. */
	static final RateLimit UPLOADS_PER_USER = new RateLimit("uploads-user", 30, Duration.ofHours(1));

	private static final int MAX_NAME_LENGTH = 255;

	private static final String FILE_COLUMNS = """
			select f.stored_file_id, c.code as category, f.original_name, f.attached_at, f.removed_at, f.created_at,
			       f.created_by, f.version, v.version_number, v.bucket, v.object_key, v.media_type, v.size_bytes,
			       v.content_hash, v.content_purged_at, v.created_at as version_created_at
			from storage.stored_file f
			join storage.file_category c on c.file_category_id = f.file_category_id
			left join storage.file_version v on v.file_version_id = f.current_version_id
			""";

	private final NamedParameterJdbcTemplate jdbc;

	private final FileCategories categories;

	private final ObjectStore objects;

	private final StorageProperties properties;

	private final RateLimiter limiter;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	FileService(NamedParameterJdbcTemplate jdbc, FileCategories categories, ObjectStore objects,
			StorageProperties properties, RateLimiter limiter, ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.categories = categories;
		this.objects = objects;
		this.properties = properties;
		this.limiter = limiter;
		this.events = events;
		this.clock = clock;
	}

	/** Lo que se guarda de un archivo, con lo necesario para decidir quién lo ve. */
	private record FileRow(UUID fileId, String category, String originalName, Instant attachedAt, Instant removedAt,
			Instant createdAt, UUID createdBy, int version, Integer versionNumber, String bucket, String objectKey,
			String mediaType, long sizeBytes, String contentHash, Instant contentPurgedAt, Instant versionCreatedAt) {
	}

	@Transactional
	public Tagged upload(Viewer uploader, String categoryCode, String originalName, byte[] content, InetAddress ip) {
		Category category = categories.find(categoryCode)
			.orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "unknown_category",
					"Esa categoría no existe", "No existe la categoría " + categoryCode + "."));
		Set<String> uploaders = category.uploaders();
		if (uploaders != null && !uploader.hasAny(uploaders)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "No tienes permiso",
					"Tu rol no puede subir archivos de esta categoría.");
		}
		limiter.check(UPLOADS_PER_USER, uploader.userId().toString());
		String mediaType = requireContent(category, content);
		Instant now = clock.instant();

		UUID fileId = jdbc.queryForObject("""
				insert into storage.stored_file (file_category_id, original_name, created_by, created_at, updated_at)
				values (:categoryId, :name, :userId, :now, :now)
				returning stored_file_id
				""", new MapSqlParameterSource().addValue("categoryId", category.id())
			.addValue("name", cleanName(originalName))
			.addValue("userId", uploader.userId())
			.addValue("now", Timestamp.from(now)), UUID.class);
		addVersion(category, fileId, 1, mediaType, content, uploader.userId(), now, ip, "created");
		return get(fileId, uploader);
	}

	@Transactional
	public Tagged replace(Viewer admin, UUID fileId, byte[] content, String ifMatch, InetAddress ip) {
		requireAdmin(admin);
		if (ifMatch == null) {
			throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "precondition_required", "Falta If-Match",
					"Manda en If-Match el ETag de GET /files/{fileId}, para no pisar el cambio de otra persona.");
		}
		FileRow file = lock(fileId);
		if (!tag(file.version()).equals(ifMatch) && !"*".equals(ifMatch)) {
			throw new ApiException(HttpStatus.PRECONDITION_FAILED, "precondition_failed", "Alguien cambió este archivo",
					"Se subió otra versión mientras lo editabas. Vuelve a cargarlo.");
		}
		if (file.removedAt() != null) {
			throw new ApiException(HttpStatus.CONFLICT, "file_removed", "El archivo ya no se usa",
					"Este archivo se retiró: sube uno nuevo.");
		}
		Category category = categories.find(file.category()).orElseThrow();
		String mediaType = requireContent(category, content);
		Instant now = clock.instant();
		MapSqlParameterSource params = new MapSqlParameterSource().addValue("fileId", fileId)
			.addValue("now", Timestamp.from(now))
			.addValue("purge", category.purgeAfterReplacedDays() == null ? null
					: Timestamp.from(now.plus(Duration.ofDays(category.purgeAfterReplacedDays()))));
		// La versión que deja de estar vigente: su contenido se borra cuando venza el plazo de la categoría
		jdbc.update("""
				update storage.file_version
				set replaced_at = :now,
				    purge_content_after = coalesce(cast(:purge as timestamptz), purge_content_after)
				where file_version_id = (select current_version_id from storage.stored_file where stored_file_id = :fileId)
				""", params);
		addVersion(category, fileId, file.versionNumber() + 1, mediaType, content, admin.userId(), now, ip,
				"replaced");
		return get(fileId, admin);
	}

	@Transactional(readOnly = true)
	public Tagged get(UUID fileId, Viewer viewer) {
		FileRow file = find(fileId).filter(row -> canRead(row, viewer)).orElseThrow(FileService::notFound);
		return new Tagged(view(file), tag(file.version()));
	}

	@Transactional(readOnly = true)
	public VersionList versions(UUID fileId, Viewer admin) {
		requireAdmin(admin);
		find(fileId).orElseThrow(FileService::notFound);
		return new VersionList(jdbc.query("""
				select version_number, media_type, size_bytes, content_hash, content_purged_at, created_at
				from storage.file_version where stored_file_id = :fileId
				order by version_number desc
				""", new MapSqlParameterSource("fileId", fileId),
				(rs, row) -> new FileVersionView(rs.getInt("version_number"), rs.getString("media_type"),
						rs.getLong("size_bytes"), rs.getString("content_hash"),
						rs.getTimestamp("content_purged_at") == null, rs.getTimestamp("created_at").toInstant())));
	}

	/** Un enlace firmado de pocos minutos para un documento privado (RNF-PRI-04). */
	@Transactional(readOnly = true)
	public DownloadLink downloadLink(UUID fileId, Viewer viewer) {
		FileRow file = find(fileId).filter(row -> canRead(row, viewer)).orElseThrow(FileService::notFound);
		Category category = categories.find(file.category()).orElseThrow();
		if (category.isPublic()) {
			throw new ApiException(HttpStatus.CONFLICT, "file_is_public", "Este archivo es público",
					"Las imágenes del catálogo se ven por su publicUrl, sin enlace firmado.");
		}
		if (file.versionNumber() == null || file.contentPurgedAt() != null) {
			throw new ApiException(HttpStatus.GONE, "content_purged", "El contenido ya se borró",
					"El registro existe, pero el archivo se borró por su plazo de retención.");
		}
		Duration ttl = properties.downloadLinkTtl();
		return new DownloadLink(objects.signedDownload(file.bucket(), file.objectKey(), ttl, file.originalName()),
				clock.instant().plus(ttl));
	}

	/**
	 * Lo que cambió en los archivos públicos desde {@code since}, del más viejo al más nuevo, para que la app de campo
	 * baje solo lo nuevo (CA3, ADR-009).
	 */
	@Transactional(readOnly = true)
	public ChangesPage changes(Instant since, String categoryCode, int limit, String after) {
		Long afterId = after == null ? null : decodeCursor(after);
		List<ChangeRow> rows = jdbc.query("""
				select l.file_change_log_id, l.stored_file_id, cast(l.action as text) as action, v.version_number,
				       v.content_hash, v.object_key, l.created_at
				from storage.file_change_log l
				join storage.stored_file f on f.stored_file_id = l.stored_file_id
				join storage.file_category c on c.file_category_id = f.file_category_id
				left join storage.file_version v on v.file_version_id = l.file_version_id
				where c.is_public and l.action <> 'content_purged' and l.created_at >= :since
				  and (cast(:category as text) is null or c.code = :category)
				  and (cast(:after as bigint) is null or l.file_change_log_id > :after)
				order by l.file_change_log_id
				limit :limit
				""", new MapSqlParameterSource().addValue("since", Timestamp.from(since))
			.addValue("category", categoryCode)
			.addValue("after", afterId)
			.addValue("limit", limit + 1), (rs, row) -> change(rs));
		String next = null;
		if (rows.size() > limit) {
			rows = rows.subList(0, limit);
			next = encodeCursor(rows.get(limit - 1).id());
		}
		return new ChangesPage(rows.stream().map(ChangeRow::view).toList(), next);
	}

	/** Un cambio con su id, que solo sirve para armar el cursor. */
	private record ChangeRow(long id, FileChangeView view) {
	}

	private ChangeRow change(ResultSet rs) throws SQLException {
		int versionNumber = rs.getInt("version_number");
		boolean hasVersion = !rs.wasNull();
		String key = rs.getString("object_key");
		return new ChangeRow(rs.getLong("file_change_log_id"),
				new FileChangeView(rs.getObject("stored_file_id", UUID.class), rs.getString("action"),
						hasVersion ? versionNumber : null, rs.getString("content_hash"),
						key == null ? null : publicUrl(key), rs.getTimestamp("created_at").toInstant()));
	}

	/** El módulo dueño confirma que usa el archivo: deja de ser huérfano. */
	@Transactional
	public void attach(UUID fileId, String categoryCode) {
		int updated = jdbc.update("""
				update storage.stored_file f set attached_at = coalesce(f.attached_at, :now), updated_at = :now
				from storage.file_category c
				where f.stored_file_id = :fileId and c.file_category_id = f.file_category_id and c.code = :category
				  and f.removed_at is null
				""", new MapSqlParameterSource().addValue("fileId", fileId)
			.addValue("category", categoryCode)
			.addValue("now", Timestamp.from(clock.instant())));
		if (updated == 0) {
			throw unusable();
		}
	}

	/** Lo que el módulo dueño necesita saber de un archivo suyo que todavía tiene contenido. */
	public record OwnedFile(UUID fileId, String originalName, String contentHash, boolean attached) {
	}

	/** El archivo de esa categoría, si existe, no se retiró y su contenido no se ha borrado. */
	@Transactional(readOnly = true)
	public Optional<OwnedFile> owned(UUID fileId, String categoryCode) {
		return find(fileId)
			.filter(file -> file.category().equals(categoryCode) && file.removedAt() == null
					&& file.objectKey() != null && file.contentPurgedAt() == null)
			.map(file -> new OwnedFile(file.fileId(), file.originalName(), file.contentHash(),
					file.attachedAt() != null));
	}

	/** El contenido de la versión actual. 422 file_not_usable si ya no está. */
	public byte[] content(UUID fileId) {
		FileRow file = find(fileId).filter(row -> row.objectKey() != null && row.contentPurgedAt() == null)
			.orElseThrow(FileService::unusable);
		return objects.get(file.bucket(), file.objectKey());
	}

	/** El archivo deja de usarse. Se conservan sus registros; la limpieza nocturna borra el contenido. */
	@Transactional
	public void remove(UUID fileId, UUID removedBy, InetAddress ip) {
		Instant now = clock.instant();
		MapSqlParameterSource params = new MapSqlParameterSource().addValue("fileId", fileId)
			.addValue("userId", removedBy)
			.addValue("now", Timestamp.from(now))
			.addValue("ip", ip == null ? null : ip.getHostAddress());
		int updated = jdbc.update("""
				update storage.stored_file set removed_at = :now, removed_by = :userId, updated_at = :now,
				       version = version + 1
				where stored_file_id = :fileId and removed_at is null
				""", params);
		if (updated == 0) {
			throw unusable();
		}
		jdbc.update("""
				insert into storage.file_change_log (stored_file_id, action, changed_by, ip_address, created_at)
				values (:fileId, 'removed', :userId, cast(:ip as inet), :now)
				""", params);
		// El contenido se borra con el plazo de la categoría, como si lo hubieran reemplazado. Sin plazo (PDF de
		// órdenes), no se borra nunca
		FileRow file = find(fileId).orElseThrow();
		Category category = categories.find(file.category()).orElseThrow();
		Integer days = category.purgeAfterReplacedDays() != null ? category.purgeAfterReplacedDays()
				: category.purgeAfterUploadDays();
		if (days != null) {
			jdbc.update("""
					update storage.file_version
					set purge_content_after = least(coalesce(purge_content_after, cast(:purge as timestamptz)),
					                                cast(:purge as timestamptz))
					where stored_file_id = :fileId and content_purged_at is null
					""", params.addValue("purge", Timestamp.from(now.plus(Duration.ofDays(days)))));
		}
	}

	/** La URL pública de una imagen del catálogo, o vacío si el archivo no es público o no existe. */
	@Transactional(readOnly = true)
	public Optional<String> publicUrl(UUID fileId) {
		return find(fileId).filter(row -> categories.find(row.category()).map(Category::isPublic).orElse(false))
			.filter(row -> row.objectKey() != null)
			.map(row -> publicUrl(row.objectKey()));
	}

	/**
	 * Las URL públicas de varias imágenes en una sola consulta, para las listas del catálogo. Los archivos que no son
	 * públicos, no existen o no tienen contenido no salen en el mapa.
	 */
	@Transactional(readOnly = true)
	public Map<UUID, String> publicUrls(Collection<UUID> fileIds) {
		if (fileIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, String> urls = new HashMap<>();
		jdbc.query(FILE_COLUMNS + "where f.stored_file_id in (:fileIds)",
				new MapSqlParameterSource("fileIds", Set.copyOf(fileIds)), (ResultSet rs) -> {
					FileRow row = row(rs);
					if (row.objectKey() != null
							&& categories.find(row.category()).map(Category::isPublic).orElse(false)) {
						urls.put(row.fileId(), publicUrl(row.objectKey()));
					}
				});
		return Map.copyOf(urls);
	}

	private void addVersion(Category category, UUID fileId, int number, String mediaType, byte[] content,
			UUID userId, Instant now, InetAddress ip, String action) {
		String hash = sha256(content);
		String bucket = category.isPublic() ? properties.publicBucket() : properties.privateBucket();
		// La llave la arma la plataforma: nunca con el nombre que mandó el usuario
		String key = category.code() + "/" + fileId + "/v" + number + "-" + hash.substring(0, 16)
				+ MediaTypes.extension(mediaType);
		MapSqlParameterSource params = new MapSqlParameterSource().addValue("fileId", fileId)
			.addValue("number", number)
			.addValue("bucket", bucket)
			.addValue("key", key)
			.addValue("mediaType", mediaType)
			.addValue("size", (long) content.length)
			.addValue("hash", hash)
			.addValue("userId", userId)
			.addValue("now", Timestamp.from(now))
			.addValue("purge", category.purgeAfterUploadDays() == null ? null
					: Timestamp.from(now.plus(Duration.ofDays(category.purgeAfterUploadDays()))))
			.addValue("action", action)
			.addValue("ip", ip == null ? null : ip.getHostAddress());
		Long versionId = jdbc.queryForObject("""
				insert into storage.file_version (stored_file_id, version_number, bucket, object_key, media_type,
				  size_bytes, content_hash, uploaded_by, purge_content_after, created_at)
				values (:fileId, :number, :bucket, :key, :mediaType, :size, :hash, :userId, :purge, :now)
				returning file_version_id
				""", params, Long.class);
		params.addValue("versionId", versionId);
		jdbc.update("""
				update storage.stored_file set current_version_id = :versionId, version = version + 1, updated_at = :now
				where stored_file_id = :fileId
				""", params);
		jdbc.update("""
				insert into storage.file_change_log (stored_file_id, file_version_id, action, changed_by, ip_address,
				  created_at)
				values (:fileId, :versionId, cast(:action as storage.file_change_action_enum), :userId, cast(:ip as inet),
				  :now)
				""", params);
		objects.put(bucket, key, content, mediaType, category.isPublic());
		events.publishEvent(new FileVersionCreated(fileId, category.code(), number, hash));
	}

	private String requireContent(Category category, byte[] content) {
		if (content.length == 0) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "empty_file", "El archivo está vacío",
					"Sube un archivo con contenido.");
		}
		if (category.maxSizeBytes() > 0 && content.length > category.maxSizeBytes()) {
			throw tooLarge(category.maxSizeBytes());
		}
		return MediaTypes.detect(content)
			.filter(category.mediaTypes()::contains)
			.orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "unsupported_file_type",
					"Ese tipo de archivo no se acepta",
					category.mediaTypes().isEmpty() ? "Esta categoría todavía no acepta archivos."
							: "Esta categoría acepta: " + String.join(", ", new java.util.TreeSet<>(category.mediaTypes()))
									+ ". Se revisa el contenido, no la extensión."));
	}

	static ApiException tooLarge(long maxBytes) {
		return new ApiException(HttpStatus.CONTENT_TOO_LARGE, "file_too_large", "El archivo es muy grande",
				"El máximo para esta categoría es " + (maxBytes / (1024 * 1024)) + " MB.");
	}

	private boolean canRead(FileRow file, Viewer viewer) {
		Category category = categories.find(file.category()).orElseThrow();
		return category.isPublic() || viewer.userId().equals(file.createdBy())
				|| viewer.hasAny(category.readers());
	}

	private static void requireAdmin(Viewer viewer) {
		if (!viewer.roles().contains("admin")) {
			throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "No tienes permiso", "Tu rol no puede hacer esto.");
		}
	}

	private Optional<FileRow> find(UUID fileId) {
		return jdbc.query(FILE_COLUMNS + "where f.stored_file_id = :fileId",
				new MapSqlParameterSource("fileId", fileId), (rs, row) -> row(rs)).stream().findFirst();
	}

	private FileRow lock(UUID fileId) {
		jdbc.query("select 1 from storage.stored_file where stored_file_id = :fileId for update",
				new MapSqlParameterSource("fileId", fileId), (rs, row) -> 1);
		return find(fileId).orElseThrow(FileService::notFound);
	}

	private static FileRow row(ResultSet rs) throws SQLException {
		int number = rs.getInt("version_number");
		Integer versionNumber = rs.wasNull() ? null : number;
		return new FileRow(rs.getObject("stored_file_id", UUID.class), rs.getString("category"),
				rs.getString("original_name"), instant(rs, "attached_at"), instant(rs, "removed_at"),
				instant(rs, "created_at"), rs.getObject("created_by", UUID.class), rs.getInt("version"), versionNumber,
				rs.getString("bucket"), rs.getString("object_key"), rs.getString("media_type"),
				rs.getLong("size_bytes"), rs.getString("content_hash"), instant(rs, "content_purged_at"),
				instant(rs, "version_created_at"));
	}

	private StoredFileView view(FileRow file) {
		boolean isPublic = categories.find(file.category()).map(Category::isPublic).orElse(false);
		FileVersionView current = file.versionNumber() == null ? null
				: new FileVersionView(file.versionNumber(), file.mediaType(), file.sizeBytes(), file.contentHash(),
						file.contentPurgedAt() == null, file.versionCreatedAt());
		return new StoredFileView(file.fileId(), file.category(), file.originalName(), file.attachedAt() != null,
				current, isPublic && file.objectKey() != null ? publicUrl(file.objectKey()) : null, file.removedAt(),
				file.createdAt());
	}

	private String publicUrl(String key) {
		String base = properties.publicUrl();
		return (base.endsWith("/") ? base : base + "/") + key;
	}

	static String tag(int version) {
		return "\"" + version + "\"";
	}

	/** El nombre solo se muestra: sin carpetas ni caracteres de control, y como mucho 255. */
	static String cleanName(String name) {
		String clean = name == null ? "" : name.replace('\\', '/');
		clean = clean.substring(clean.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").strip();
		if (clean.length() > MAX_NAME_LENGTH) {
			clean = clean.substring(0, MAX_NAME_LENGTH);
		}
		return clean.isEmpty() ? "archivo" : clean;
	}

	private static String sha256(byte[] content) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("La JVM no tiene SHA-256", ex);
		}
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp value = rs.getTimestamp(column);
		return value == null ? null : value.toInstant();
	}

	private static String encodeCursor(long id) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(Long.toString(id).getBytes(StandardCharsets.UTF_8));
	}

	private static long decodeCursor(String cursor) {
		try {
			return Long.parseLong(new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8));
		}
		catch (IllegalArgumentException ex) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_cursor", "El cursor no es válido",
					"Usa el nextCursor que devolvió la página anterior.");
		}
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "not_found", "No existe ese archivo",
				"No encontramos el archivo.");
	}

	private static ApiException unusable() {
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "file_not_usable", "Ese archivo no se puede usar",
				"El archivo no existe, es de otra categoría o ya se retiró.");
	}

}
