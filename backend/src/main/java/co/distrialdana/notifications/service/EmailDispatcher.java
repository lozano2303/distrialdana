package co.distrialdana.notifications.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.notifications.service.EmailProvider.OutgoingEmail;
import co.distrialdana.platform.AdvisoryLock;
import co.distrialdana.security.Accounts;

/**
 * Envía la cola de correos desde el worker (03-notifications.dbml, email_delivery).
 * <ul>
 * <li>Toma una tanda de pendientes y la marca {@code sending}; envía fuera de la transacción, uno por uno.</li>
 * <li>Si el proveedor falla, cada reintento espera más que el anterior; al quinto intento queda {@code failed}.</li>
 * <li>Si el worker se cae a mitad de un envío, el correo vuelve a la cola a los 10 minutos. Por eso, en el peor caso,
 * un correo puede llegar dos veces; nunca se pierde.</li>
 * <li>Si la cuenta quedó inactiva antes de enviarlo, el correo se cancela.</li>
 * </ul>
 */
@Service
public class EmailDispatcher {

	/** Cuánto espera cada reintento: después del 1.er intento fallido, del 2.º, del 3.º y del 4.º. */
	static final List<Duration> BACKOFF = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15),
			Duration.ofMinutes(60));

	static final int MAX_ATTEMPTS = BACKOFF.size() + 1;

	static final Duration STUCK_AFTER = Duration.ofMinutes(10);

	static final int BATCH = 20;

	static final long LOCK_KEY = 0x656d61696c717565L;

	private static final int MAX_ERROR = 500;

	private static final Pattern EMAIL = Pattern.compile("[\\w.%+-]+@[\\w.-]+");

	private static final Logger log = LoggerFactory.getLogger(EmailDispatcher.class);

	private final NamedParameterJdbcTemplate jdbc;

	private final TransactionTemplate tx;

	private final AdvisoryLock lock;

	private final EmailProvider provider;

	private final Accounts accounts;

	private final Clock clock;

	EmailDispatcher(NamedParameterJdbcTemplate jdbc, TransactionTemplate tx, AdvisoryLock lock, EmailProvider provider,
			Accounts accounts, Clock clock) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.lock = lock;
		this.provider = provider;
		this.accounts = accounts;
		this.clock = clock;
	}

	/** Lo que hizo una pasada. */
	public record Result(int sent, int retrying, int failed, int cancelled, int rescued) {
	}

	private record Claimed(long id, UUID recipientId, String to, String subject, String body, int attempts) {
	}

	/** Una pasada por la cola; vacío si otro worker la estaba haciendo. */
	public Optional<Result> run() {
		return lock.runExclusively(LOCK_KEY, () -> {
			int rescued = rescueStuck();
			int sent = 0;
			int retrying = 0;
			int failed = 0;
			int cancelled = 0;
			for (Claimed email : claim()) {
				switch (deliver(email)) {
					case SENT -> sent++;
					case RETRYING -> retrying++;
					case FAILED -> failed++;
					case CANCELLED -> cancelled++;
				}
			}
			Result result = new Result(sent, retrying, failed, cancelled, rescued);
			if (sent + retrying + failed + cancelled + rescued > 0) {
				log.info("Cola de correos: {} enviados, {} por reintentar, {} fallidos, {} cancelados, {} rescatados",
						sent, retrying, failed, cancelled, rescued);
			}
			return result;
		});
	}

	private enum Outcome {

		SENT, RETRYING, FAILED, CANCELLED

	}

	private int rescueStuck() {
		Instant now = clock.instant();
		Integer rows = tx.execute(status -> jdbc.update("""
				update notifications.email_delivery set status = 'pending', next_attempt_at = :now, updated_at = :now
				where status = 'sending' and updated_at < :cutoff
				""", new MapSqlParameterSource().addValue("now", Timestamp.from(now))
			.addValue("cutoff", Timestamp.from(now.minus(STUCK_AFTER)))));
		return rows == null ? 0 : rows;
	}

	private List<Claimed> claim() {
		Instant now = clock.instant();
		List<Claimed> claimed = tx.execute(status -> jdbc.query("""
				update notifications.email_delivery set status = 'sending', updated_at = :now
				where email_delivery_id in (
				  select email_delivery_id from notifications.email_delivery
				  where status = 'pending' and next_attempt_at <= :now
				  order by next_attempt_at, email_delivery_id
				  limit :limit
				  for update skip locked)
				returning email_delivery_id, recipient_app_user_id, recipient_email, subject, body, attempts
				""", new MapSqlParameterSource().addValue("now", Timestamp.from(now)).addValue("limit", BATCH),
				(rs, row) -> new Claimed(rs.getLong(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
						rs.getString(5), rs.getInt(6))));
		return claimed == null ? List.of() : claimed;
	}

	private Outcome deliver(Claimed email) {
		if (email.body() == null || (email.recipientId() != null && accounts.contactOf(email.recipientId()).isEmpty())) {
			finish(email.id(), "cancelled", email.attempts(), null, null, null);
			return Outcome.CANCELLED;
		}
		int attempts = email.attempts() + 1;
		try {
			String messageId = provider.send(new OutgoingEmail(email.to(), email.subject(), email.body()));
			finish(email.id(), "sent", attempts, null, null, messageId);
			return Outcome.SENT;
		}
		catch (RuntimeException ex) {
			String error = describe(ex);
			if (attempts >= MAX_ATTEMPTS) {
				log.warn("Correo {} fallido tras {} intentos: {}", email.id(), attempts, error);
				finish(email.id(), "failed", attempts, null, error, null);
				return Outcome.FAILED;
			}
			finish(email.id(), "pending", attempts, clock.instant().plus(BACKOFF.get(attempts - 1)), error, null);
			return Outcome.RETRYING;
		}
	}

	private void finish(long id, String status, int attempts, Instant nextAttemptAt, String error, String messageId) {
		Instant now = clock.instant();
		tx.executeWithoutResult(t -> jdbc.update("""
				update notifications.email_delivery
				set status = cast(:status as notifications.email_status_enum), attempts = :attempts,
				  next_attempt_at = :next, last_error = coalesce(:error, last_error),
				  provider_message_id = :messageId,
				  sent_at = case when :status = 'sent' then cast(:now as timestamptz) end, updated_at = :now
				where email_delivery_id = :id
				""", new MapSqlParameterSource().addValue("id", id)
			.addValue("status", status)
			.addValue("attempts", attempts)
			.addValue("next", nextAttemptAt == null ? null : Timestamp.from(nextAttemptAt))
			.addValue("error", error)
			.addValue("messageId", messageId)
			.addValue("now", Timestamp.from(now))));
	}

	/** El error sin direcciones de correo, que pueden venir en la respuesta del servidor SMTP. */
	static String describe(Throwable ex) {
		Throwable root = ex;
		while (root.getCause() != null && root.getCause() != root) {
			root = root.getCause();
		}
		String message = root.getClass().getSimpleName() + (root.getMessage() == null ? "" : ": " + root.getMessage());
		message = EMAIL.matcher(message).replaceAll("[correo]").strip();
		return message.length() > MAX_ERROR ? message.substring(0, MAX_ERROR) : message;
	}

}
