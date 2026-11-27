package co.distrialdana.notifications.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.platform.AdvisoryLock;

/**
 * La purga nocturna de avisos (03-notifications.dbml, retención): los borrados por su dueño, los leídos a los 180 días
 * y los sin leer a los 365; y los correos ya enviados, fallidos o cancelados, a los 90. Por tandas, con un candado para que dos workers no lo hagan a la vez.
 */
@Service
public class NotificationPurge {

	static final Duration READ_KEPT = Duration.ofDays(180);

	static final Duration UNREAD_KEPT = Duration.ofDays(365);

	static final Duration EMAIL_KEPT = Duration.ofDays(90);

	static final int BATCH = 1000;

	private static final int MAX_BATCHES = 100;

	static final long LOCK_KEY = 0x6e6f746963657331L;

	private static final Logger log = LoggerFactory.getLogger(NotificationPurge.class);

	private final NamedParameterJdbcTemplate jdbc;

	private final TransactionTemplate tx;

	private final AdvisoryLock lock;

	private final Clock clock;

	NotificationPurge(NamedParameterJdbcTemplate jdbc, TransactionTemplate tx, AdvisoryLock lock, Clock clock) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.lock = lock;
		this.clock = clock;
	}

	/** Cuántos avisos borró; -1 si otro worker la estaba haciendo. */
	public int run() {
		int deleted = lock.runExclusively(LOCK_KEY, () -> {
			Instant now = clock.instant();
			MapSqlParameterSource params = new MapSqlParameterSource().addValue("limit", BATCH)
				.addValue("readCutoff", Timestamp.from(now.minus(READ_KEPT)))
				.addValue("unreadCutoff", Timestamp.from(now.minus(UNREAD_KEPT)));
			int total = 0;
			for (int batch = 0; batch < MAX_BATCHES; batch++) {
				Integer count = tx.execute(status -> jdbc.update("""
						delete from notifications.notification where notification_id in (
						  select notification_id from notifications.notification
						  where dismissed_at is not null or read_at < :readCutoff or created_at < :unreadCutoff
						  limit :limit)
						""", params));
				int rows = count == null ? 0 : count;
				total += rows;
				if (rows < BATCH) {
					break;
				}
			}
			int emails = purgeEmails(now);
			log.info("Purga de avisos: {} avisos y {} correos borrados", total, emails);
			return total + emails;
		}).orElse(-1);
		return deleted;
	}

	/** Los correos enviados, fallidos o cancelados hace más de 90 días. Los pendientes nunca se borran. */
	private int purgeEmails(Instant now) {
		MapSqlParameterSource params = new MapSqlParameterSource().addValue("limit", BATCH)
			.addValue("cutoff", Timestamp.from(now.minus(EMAIL_KEPT)));
		int total = 0;
		for (int batch = 0; batch < MAX_BATCHES; batch++) {
			Integer count = tx.execute(status -> jdbc.update("""
					delete from notifications.email_delivery where email_delivery_id in (
					  select email_delivery_id from notifications.email_delivery
					  where status in ('sent', 'failed', 'cancelled') and updated_at < :cutoff
					  limit :limit)
					""", params));
			int rows = count == null ? 0 : count;
			total += rows;
			if (rows < BATCH) {
				break;
			}
		}
		return total;
	}

}
