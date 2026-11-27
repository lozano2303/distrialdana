package co.distrialdana.notifications.service;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.notifications.Notifications.Notice;
import co.distrialdana.platform.ApiException;
import co.distrialdana.realtime.RealtimeSignals;

/**
 * Los avisos dentro de la plataforma (HU-NOT-001).
 * <ul>
 * <li>Cada aviso se guarda ya armado con su plantilla: queda como se vio aunque la plantilla cambie.</li>
 * <li>Un mismo evento no genera dos veces el mismo aviso para la misma persona.</li>
 * <li>Si el tipo va también por correo, el correo se encola junto con el aviso (CA2).</li>
 * <li>Cada aviso nuevo le llega al instante a quien tenga la plataforma abierta ({@link NotificationPush}).</li>
 * <li>Cada persona solo ve los suyos (CA4); borrar los esconde al instante y la purga los elimina después.</li>
 * </ul>
 */
@Service
public class NotificationService {

	private static final Pattern VARIABLE = Pattern.compile("\\{\\{(\\w+)}}");

	private static final int MAX_TITLE = 150;

	private final NamedParameterJdbcTemplate jdbc;

	private final Clock clock;

	private final EmailQueue emails;

	private final RealtimeSignals signals;

	NotificationService(NamedParameterJdbcTemplate jdbc, Clock clock, EmailQueue emails, RealtimeSignals signals) {
		this.jdbc = jdbc;
		this.clock = clock;
		this.emails = emails;
		this.signals = signals;
	}

	public record NotificationView(UUID notificationId, String type, String title, String body, String linkPath,
			boolean read, Instant createdAt) {
	}

	/** Una página de avisos. {@code nextCursor} es null cuando no hay más. */
	public record NotificationPage(List<NotificationView> items, String nextCursor) {

		public NotificationPage {
			items = List.copyOf(items);
		}

	}

	private record Template(short typeId, String subject, String body) {
	}

	private record Row(NotificationView view, Instant createdAt) {
	}

	@Transactional
	public boolean create(Notice notice) {
		List<Template> found = jdbc.query("""
				select t.notification_type_id, p.subject, p.body
				from notifications.notification_type t
				join notifications.notification_template p
				  on p.notification_type_id = t.notification_type_id and p.channel = 'in_app'
				where t.code = :code and t.is_active
				""", new MapSqlParameterSource("code", notice.typeCode()),
				(rs, row) -> new Template(rs.getShort(1), rs.getString(2), rs.getString(3)));
		if (found.isEmpty()) {
			return false;
		}
		Template template = found.getFirst();
		String title = render(template.subject(), notice.values());
		List<UUID> inserted = jdbc.queryForList("""
				insert into notifications.notification (notification_type_id, recipient_app_user_id, title, body,
				  link_path, source_module, source_entity_id, source_event_id, created_at)
				values (:typeId, :recipient, :title, :body, :link, :module, :entity, :event, :now)
				on conflict (source_event_id, recipient_app_user_id, notification_type_id) do nothing
				returning notification_id
				""", new MapSqlParameterSource().addValue("typeId", template.typeId())
			.addValue("recipient", notice.recipientId())
			.addValue("title", title.length() > MAX_TITLE ? title.substring(0, MAX_TITLE) : title)
			.addValue("body", render(template.body(), notice.values()))
			.addValue("link", notice.linkPath())
			.addValue("module", notice.sourceModule())
			.addValue("entity", notice.sourceEntityId())
			.addValue("event", notice.sourceEventId())
			.addValue("now", Timestamp.from(clock.instant())), UUID.class);
		if (inserted.isEmpty()) {
			return false;
		}
		// En la misma transacción: si el Outbox entrega el evento otra vez, tampoco se repite el correo
		emails.enqueue(template.typeId(), inserted.getFirst(), notice.recipientId(), notice.values());
		// Y el aviso al instante: PostgreSQL solo lo entrega si esta transacción se confirma (ADR-016)
		signals.notify(NotificationPush.TYPE, Map.of("userId", notice.recipientId().toString(), "notificationId",
				inserted.getFirst().toString()));
		return true;
	}

	/** Un aviso de una persona, si es suyo y no lo borró. */
	@Transactional(readOnly = true)
	public Optional<NotificationView> find(UUID userId, UUID notificationId) {
		return jdbc.query("""
				select n.notification_id, t.code, n.title, n.body, n.link_path, n.read_at, n.created_at
				from notifications.notification n
				join notifications.notification_type t on t.notification_type_id = n.notification_type_id
				where n.notification_id = :id and n.recipient_app_user_id = :userId and n.dismissed_at is null
				""", new MapSqlParameterSource().addValue("id", notificationId).addValue("userId", userId),
				(rs, row) -> row(rs).view()).stream().findFirst();
	}

	/** Los avisos de una persona, los más nuevos primero, sin los que borró. */
	@Transactional(readOnly = true)
	public NotificationPage list(UUID userId, boolean unreadOnly, int limit, String after) {
		Cursor cursor = after == null ? null : Cursor.decode(after);
		List<Row> rows = jdbc.query("""
				select n.notification_id, t.code, n.title, n.body, n.link_path, n.read_at, n.created_at
				from notifications.notification n
				join notifications.notification_type t on t.notification_type_id = n.notification_type_id
				where n.recipient_app_user_id = :userId and n.dismissed_at is null
				  and (not :unreadOnly or n.read_at is null)
				  and (cast(:afterAt as timestamptz) is null
				       or (n.created_at, n.notification_id) < (cast(:afterAt as timestamptz), cast(:afterId as uuid)))
				order by n.created_at desc, n.notification_id desc
				limit :limit
				""", new MapSqlParameterSource().addValue("userId", userId)
			.addValue("unreadOnly", unreadOnly)
			.addValue("afterAt", cursor == null ? null : Timestamp.from(cursor.createdAt()))
			.addValue("afterId", cursor == null ? null : cursor.id())
			.addValue("limit", limit + 1), (rs, row) -> row(rs));
		String next = null;
		if (rows.size() > limit) {
			rows = rows.subList(0, limit);
			Row last = rows.get(limit - 1);
			next = new Cursor(last.createdAt(), last.view().notificationId()).encode();
		}
		return new NotificationPage(rows.stream().map(Row::view).toList(), next);
	}

	/** El número de la campana (CA3). */
	@Transactional(readOnly = true)
	public int unreadCount(UUID userId) {
		Integer count = jdbc.queryForObject("""
				select count(*) from notifications.notification
				where recipient_app_user_id = :userId and read_at is null and dismissed_at is null
				""", new MapSqlParameterSource("userId", userId), Integer.class);
		return count == null ? 0 : count;
	}

	@Transactional
	public void markRead(UUID userId, UUID notificationId) {
		int updated = jdbc.update("""
				update notifications.notification set read_at = coalesce(read_at, greatest(:now, created_at))
				where notification_id = :id and recipient_app_user_id = :userId and dismissed_at is null
				""", params(userId).addValue("id", notificationId));
		if (updated == 0) {
			throw notFound();
		}
	}

	@Transactional
	public void markAllRead(UUID userId) {
		jdbc.update("""
				update notifications.notification set read_at = greatest(:now, created_at)
				where recipient_app_user_id = :userId and read_at is null and dismissed_at is null
				""", params(userId));
	}

	@Transactional
	public void dismiss(UUID userId, UUID notificationId) {
		int updated = jdbc.update("""
				update notifications.notification set dismissed_at = greatest(:now, created_at)
				where notification_id = :id and recipient_app_user_id = :userId and dismissed_at is null
				""", params(userId).addValue("id", notificationId));
		if (updated == 0) {
			throw notFound();
		}
	}

	@Transactional
	public void dismissAll(UUID userId) {
		jdbc.update("""
				update notifications.notification set dismissed_at = greatest(:now, created_at)
				where recipient_app_user_id = :userId and dismissed_at is null
				""", params(userId));
	}

	/** Cambia cada {{variable}} por su valor; una variable que no llegó queda vacía. */
	static String render(String template, Map<String, String> values) {
		Matcher matcher = VARIABLE.matcher(template);
		StringBuilder out = new StringBuilder();
		while (matcher.find()) {
			matcher.appendReplacement(out, Matcher.quoteReplacement(values.getOrDefault(matcher.group(1), "")));
		}
		matcher.appendTail(out);
		return out.toString().strip();
	}

	private MapSqlParameterSource params(UUID userId) {
		return new MapSqlParameterSource().addValue("userId", userId).addValue("now", Timestamp.from(clock.instant()));
	}

	private static Row row(ResultSet rs) throws SQLException {
		Instant createdAt = rs.getTimestamp("created_at").toInstant();
		return new Row(new NotificationView(rs.getObject("notification_id", UUID.class), rs.getString("code"),
				rs.getString("title"), rs.getString("body"), rs.getString("link_path"),
				rs.getTimestamp("read_at") != null, createdAt), createdAt);
	}

	private record Cursor(Instant createdAt, UUID id) {

		String encode() {
			String raw = createdAt.getEpochSecond() + "_" + createdAt.getNano() + "_" + id;
			return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
		}

		static Cursor decode(String value) {
			try {
				String[] parts = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8).split("_");
				return new Cursor(Instant.ofEpochSecond(Long.parseLong(parts[0]), Integer.parseInt(parts[1])),
						UUID.fromString(parts[2]));
			}
			catch (IllegalArgumentException | ArrayIndexOutOfBoundsException ex) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_cursor", "El cursor no es válido",
						"Usa el nextCursor que devolvió la página anterior.");
			}
		}

	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "not_found", "No existe ese aviso", "No encontramos el aviso.");
	}

}
