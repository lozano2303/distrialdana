package co.distrialdana.storage.service;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La limpieza nocturna de archivos (02-storage.dbml, retención; RNF-AUD-02 y RNF-PRI-05).
 * <ol>
 * <li>Los huérfanos, que nadie confirmó en 24 horas, se retiran a nombre del sistema.</li>
 * <li>Se borra el contenido de cada versión vencida; su registro se conserva siempre.</li>
 * </ol>
 * Primero se borra el objeto y después se marca: si algo falla, la noche siguiente se intenta otra vez. Un candado de
 * PostgreSQL evita que dos workers limpien a la vez.
 */
@Service
public class FileCleanup {

	static final Duration ORPHAN_AFTER = Duration.ofHours(24);

	static final int BATCH = 500;

	/** Hasta 100 tandas por noche: si hay más, sigue la próxima. */
	private static final int MAX_BATCHES = 100;

	/** Llave del candado de esta tarea en pg_advisory_lock ("storage-cleanup"). */
	static final long LOCK_KEY = 0x73746f7261676531L;

	private static final Logger log = LoggerFactory.getLogger(FileCleanup.class);

	private final NamedParameterJdbcTemplate jdbc;

	private final TransactionTemplate tx;

	private final ObjectStore objects;

	private final Clock clock;

	FileCleanup(NamedParameterJdbcTemplate jdbc, TransactionTemplate tx, ObjectStore objects, Clock clock) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.objects = objects;
		this.clock = clock;
	}

	/** Lo que hizo una limpieza. {@code ran} es false si otro worker la estaba haciendo. */
	public record Result(boolean ran, int orphans, int purged, int failed) {
	}

	private record Pending(long versionId, UUID fileId, String bucket, String key) {
	}

	public Result run() {
		// El candado vive en su propia conexión mientras dura la limpieza; el trabajo usa otras
		Result result = jdbc.getJdbcTemplate().execute((ConnectionCallback<Result>) connection -> {
			if (!lock(connection, "select pg_try_advisory_lock(?)")) {
				return new Result(false, 0, 0, 0);
			}
			try {
				Instant now = clock.instant();
				int orphans = retireOrphans(now);
				int[] purged = purgeContent(now);
				return new Result(true, orphans, purged[0], purged[1]);
			}
			finally {
				lock(connection, "select pg_advisory_unlock(?)");
			}
		});
		if (result != null && result.ran()) {
			log.info("Limpieza de archivos: {} huérfanos retirados, {} contenidos borrados, {} fallaron",
					result.orphans(), result.purged(), result.failed());
		}
		return result;
	}

	private static boolean lock(java.sql.Connection connection, String sql) throws java.sql.SQLException {
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setLong(1, LOCK_KEY);
			try (ResultSet rs = statement.executeQuery()) {
				return rs.next() && rs.getBoolean(1);
			}
		}
	}

	/** Retira los huérfanos y deja su contenido listo para borrarse ya. */
	private int retireOrphans(Instant now) {
		Integer retired = tx.execute(status -> {
			MapSqlParameterSource params = new MapSqlParameterSource().addValue("now", Timestamp.from(now))
				.addValue("cutoff", Timestamp.from(now.minus(ORPHAN_AFTER)));
			List<UUID> ids = jdbc.queryForList("""
					update storage.stored_file set removed_at = :now, updated_at = :now, version = version + 1
					where attached_at is null and removed_at is null and created_at < :cutoff
					returning stored_file_id
					""", params, UUID.class);
			if (ids.isEmpty()) {
				return 0;
			}
			params.addValue("ids", ids);
			jdbc.update("""
					insert into storage.file_change_log (stored_file_id, action, created_at)
					select stored_file_id, 'removed', :now from storage.stored_file where stored_file_id in (:ids)
					""", params);
			jdbc.update("""
					update storage.file_version set purge_content_after = :now
					where stored_file_id in (:ids) and content_purged_at is null
					""", params);
			return ids.size();
		});
		return retired == null ? 0 : retired;
	}

	/** Borra el contenido vencido por tandas. Devuelve cuántos se borraron y cuántos fallaron. */
	private int[] purgeContent(Instant now) {
		int purged = 0;
		int failed = 0;
		long afterId = 0;
		for (int batch = 0; batch < MAX_BATCHES; batch++) {
			List<Pending> pending = jdbc.query("""
					select file_version_id, stored_file_id, bucket, object_key from storage.file_version
					where content_purged_at is null and purge_content_after <= :now and file_version_id > :after
					order by file_version_id
					limit :limit
					""", new MapSqlParameterSource().addValue("now", Timestamp.from(now))
				.addValue("after", afterId)
				.addValue("limit", BATCH),
					(rs, row) -> new Pending(rs.getLong("file_version_id"), rs.getObject("stored_file_id", UUID.class),
							rs.getString("bucket"), rs.getString("object_key")));
			for (Pending version : pending) {
				afterId = version.versionId();
				try {
					objects.delete(version.bucket(), version.key());
				}
				catch (RuntimeException ex) {
					// Se intenta otra vez la próxima noche; la llave del objeto no lleva datos personales
					log.warn("No se pudo borrar {}/{}: {}", version.bucket(), version.key(), ex.getMessage());
					failed++;
					continue;
				}
				tx.executeWithoutResult(status -> markPurged(version, now));
				purged++;
			}
			if (pending.size() < BATCH) {
				break;
			}
		}
		return new int[] { purged, failed };
	}

	private void markPurged(Pending version, Instant now) {
		MapSqlParameterSource params = new MapSqlParameterSource().addValue("versionId", version.versionId())
			.addValue("fileId", version.fileId())
			.addValue("now", Timestamp.from(now));
		int updated = jdbc.update("""
				update storage.file_version set content_purged_at = :now
				where file_version_id = :versionId and content_purged_at is null
				""", params);
		if (updated == 1) {
			jdbc.update("""
					insert into storage.file_change_log (stored_file_id, file_version_id, action, created_at)
					values (:fileId, :versionId, 'content_purged', :now)
					""", params);
		}
	}

}
