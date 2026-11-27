package co.distrialdana.security.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.platform.AdvisoryLock;

/**
 * La purga nocturna de Security (01-security.dbml, retención; RNF-AUD-03).
 * <ul>
 * <li>Intentos de inicio de sesión: 90 días.</li>
 * <li>Sesiones vencidas o cerradas, con sus tokens de renovación: 30 días después.</li>
 * <li>Códigos usados o vencidos: 30 días después.</li>
 * </ul>
 * audit_log, user_status_history y policy_acceptance nunca se borran. Borra por tandas, cada una en su transacción.
 */
@Service
public class SecurityPurge {

	static final Duration ATTEMPTS_KEPT = Duration.ofDays(90);

	static final Duration SESSIONS_AND_CODES_KEPT = Duration.ofDays(30);

	static final int BATCH = 1000;

	/** Hasta 100 tandas por tabla y por noche: si hay más, sigue la próxima. */
	private static final int MAX_BATCHES = 100;

	/** Llave del candado de esta tarea en pg_advisory_lock ("security-purge"). */
	static final long LOCK_KEY = 0x7365637572697479L;

	private static final Logger log = LoggerFactory.getLogger(SecurityPurge.class);

	private final NamedParameterJdbcTemplate jdbc;

	private final TransactionTemplate tx;

	private final AdvisoryLock lock;

	private final Clock clock;

	SecurityPurge(NamedParameterJdbcTemplate jdbc, TransactionTemplate tx, AdvisoryLock lock, Clock clock) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.lock = lock;
		this.clock = clock;
	}

	/** Cuántas filas borró de cada tabla. {@code ran} es false si otro worker la estaba haciendo. */
	public record Result(boolean ran, int attempts, int sessions, int refreshTokens, int codes) {
	}

	public Result run() {
		Result result = lock.runExclusively(LOCK_KEY, () -> {
			Instant now = clock.instant();
			int attempts = purgeAttempts(now.minus(ATTEMPTS_KEPT));
			int[] sessions = purgeSessions(now.minus(SESSIONS_AND_CODES_KEPT));
			int codes = purgeCodes(now.minus(SESSIONS_AND_CODES_KEPT));
			return new Result(true, attempts, sessions[0], sessions[1], codes);
		}).orElse(new Result(false, 0, 0, 0, 0));
		if (result.ran()) {
			log.info("Purga de seguridad: {} intentos, {} sesiones, {} tokens de renovación y {} códigos borrados",
					result.attempts(), result.sessions(), result.refreshTokens(), result.codes());
		}
		return result;
	}

	private int purgeAttempts(Instant cutoff) {
		return inBatches("""
				delete from security.login_attempt where login_attempt_id in (
				  select login_attempt_id from security.login_attempt where created_at < :cutoff limit :limit)
				""", cutoff);
	}

	private int purgeCodes(Instant cutoff) {
		return inBatches("""
				delete from security.verification_code where verification_code_id in (
				  select verification_code_id from security.verification_code
				  where used_at < :cutoff or expires_at < :cutoff limit :limit)
				""", cutoff);
	}

	/** Primero los tokens de renovación de cada sesión, que la referencian, y después la sesión. */
	private int[] purgeSessions(Instant cutoff) {
		int sessions = 0;
		int tokens = 0;
		for (int batch = 0; batch < MAX_BATCHES; batch++) {
			int[] deleted = tx.execute(status -> {
				MapSqlParameterSource params = params(cutoff);
				List<Long> ids = jdbc.queryForList("""
						select auth_session_id from security.auth_session
						where revoked_at < :cutoff or expires_at < :cutoff
						limit :limit
						for update skip locked
						""", params, Long.class);
				if (ids.isEmpty()) {
					return new int[] { 0, 0 };
				}
				params.addValue("ids", ids);
				int refresh = jdbc.update("delete from security.refresh_token where auth_session_id in (:ids)", params);
				int removed = jdbc.update("delete from security.auth_session where auth_session_id in (:ids)", params);
				return new int[] { removed, refresh };
			});
			sessions += deleted[0];
			tokens += deleted[1];
			if (deleted[0] < BATCH) {
				break;
			}
		}
		return new int[] { sessions, tokens };
	}

	private int inBatches(String sql, Instant cutoff) {
		int total = 0;
		for (int batch = 0; batch < MAX_BATCHES; batch++) {
			Integer deleted = tx.execute(status -> jdbc.update(sql, params(cutoff)));
			int count = deleted == null ? 0 : deleted;
			total += count;
			if (count < BATCH) {
				break;
			}
		}
		return total;
	}

	private static MapSqlParameterSource params(Instant cutoff) {
		return new MapSqlParameterSource().addValue("cutoff", Timestamp.from(cutoff)).addValue("limit", BATCH);
	}

}
