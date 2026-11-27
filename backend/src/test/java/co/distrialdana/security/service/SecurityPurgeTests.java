package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

/** RNF-AUD-03: la purga nocturna borra lo vencido y deja lo que todavía sirve. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@ActiveProfiles("worker")
class SecurityPurgeTests {

	@Autowired
	private SecurityPurge purge;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private MutableClock clock;

	@Autowired
	private ApplicationContext context;

	private UUID userId;

	private Instant now;

	@BeforeEach
	void setUp() {
		now = Instant.now();
		clock.set(now);
		userId = tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(),
				UserType.CUSTOMER, "purga-" + UUID.randomUUID() + "@example.com")).getId());
	}

	private Timestamp ago(int days) {
		return Timestamp.from(now.minus(Duration.ofDays(days)));
	}

	private void attempt(int daysAgo) {
		jdbc.update("""
				insert into security.login_attempt (app_user_id, email_attempted, is_successful, created_at)
				values (?, 'purga@example.com', true, ?)
				""", userId, ago(daysAgo));
	}

	/** Una sesión creada hace {@code daysAgo} días, de 30 días, con un token de renovación. */
	private long session(int daysAgo, Integer revokedDaysAgo) {
		Long id = jdbc.queryForObject("""
				insert into security.auth_session (app_user_id, jti, created_at, expires_at, revoked_at, revoke_reason)
				values (?, ?, ?, ?, ?, cast(? as security.session_revoke_reason_enum))
				returning auth_session_id
				""", Long.class, userId, UUID.randomUUID(), ago(daysAgo), ago(daysAgo - 30),
				revokedDaysAgo == null ? null : ago(revokedDaysAgo), revokedDaysAgo == null ? null : "logout");
		jdbc.update("""
				insert into security.refresh_token (auth_session_id, token_hash, created_at, expires_at)
				values (?, ?, ?, ?)
				""", id, UUID.randomUUID().toString(), ago(daysAgo), ago(daysAgo - 30));
		return id;
	}

	private void code(int daysAgo, boolean used) {
		jdbc.update("""
				insert into security.verification_code (app_user_id, purpose, code_hash, created_at, expires_at, used_at)
				values (?, 'account_activation', 'hash', ?, ?, ?)
				""", userId, ago(daysAgo), Timestamp.from(now.minus(Duration.ofDays(daysAgo)).plus(Duration.ofMinutes(15))),
				used ? ago(daysAgo) : null);
	}

	private int count(String table) {
		return jdbc.queryForObject("select count(*) from security." + table + " where app_user_id = ?", Integer.class,
				userId);
	}

	@Test
	void whatExpiredLongAgoIsDeletedAndTheRestStays() {
		attempt(91);
		attempt(89);
		long old = session(70, null); // venció hace 40 días
		session(40, 31); // se cerró hace 31 días
		long recent = session(50, null); // venció hace 20 días: todavía se guarda
		session(1, null); // vigente
		code(31, true);
		code(31, false); // venció hace 31 días sin usarse
		code(10, true);

		SecurityPurge.Result result = purge.run();

		assertThat(result.ran()).isTrue();
		assertThat(count("login_attempt")).isEqualTo(1);
		assertThat(count("auth_session")).isEqualTo(2);
		assertThat(jdbc.queryForObject("select count(*) from security.auth_session where auth_session_id in (?, ?)",
				Integer.class, old, recent)).isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				select count(*) from security.refresh_token t join security.auth_session s using (auth_session_id)
				where s.app_user_id = ?
				""", Integer.class, userId)).isEqualTo(2);
		assertThat(count("verification_code")).isEqualTo(1);
		// La cuenta y su historia no se tocan
		assertThat(users.findById(userId)).isPresent();

		// Repetirla no borra nada más
		purge.run();
		assertThat(count("auth_session")).isEqualTo(2);
	}

	@Test
	void twoWorkersDoNotPurgeAtTheSameTime() throws Exception {
		try (Connection other = dataSource.getConnection();
				PreparedStatement lock = other.prepareStatement("select pg_advisory_lock(?)")) {
			lock.setLong(1, SecurityPurge.LOCK_KEY);
			lock.execute();
			assertThat(purge.run().ran()).isFalse();
			try (PreparedStatement unlock = other.prepareStatement("select pg_advisory_unlock(?)")) {
				unlock.setLong(1, SecurityPurge.LOCK_KEY);
				unlock.execute();
			}
		}
		assertThat(purge.run().ran()).isTrue();
	}

	@Test
	void theWorkerSchedulesThePurge() {
		assertThat(context.getBeansOfType(ScheduledTaskHolder.class).values())
			.flatExtracting(ScheduledTaskHolder::getScheduledTasks)
			.extracting(task -> task.getTask().toString())
			.anyMatch(name -> name.contains("SecurityPurgeJob.run"));
		context.getBean(SecurityPurgeJob.class).run();
	}

}
