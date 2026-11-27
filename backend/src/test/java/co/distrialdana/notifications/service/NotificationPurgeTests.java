package co.distrialdana.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.context.ActiveProfiles;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;

/** La purga de avisos: borrados ya, leídos a los 180 días y sin leer a los 365. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@ActiveProfiles("worker")
class NotificationPurgeTests {

	@Autowired
	private NotificationPurge purge;

	@Autowired
	private JdbcTemplate jdbc;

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
		userId = UUID.randomUUID();
	}

	private void notice(int createdDaysAgo, Integer readDaysAgo, boolean dismissed) {
		Timestamp created = Timestamp.from(now.minus(Duration.ofDays(createdDaysAgo)));
		jdbc.update("""
				insert into notifications.notification (notification_type_id, recipient_app_user_id, title, body,
				  created_at, read_at, dismissed_at)
				select notification_type_id, ?, 'Aviso', 'Texto', ?, ?, ? from notifications.notification_type
				where code = 'password_changed'
				""", userId, created, readDaysAgo == null ? null : Timestamp.from(now.minus(Duration.ofDays(readDaysAgo))),
				dismissed ? created : null);
	}

	@Test
	void oldAndDismissedNoticesGoAway() {
		notice(1, null, true); // borrado por su dueño
		notice(200, 181, false); // leído hace más de 180 días
		notice(200, 100, false); // leído hace 100: se queda
		notice(366, null, false); // sin leer hace más de un año
		notice(300, null, false); // sin leer hace 300: se queda

		assertThat(purge.run()).isGreaterThanOrEqualTo(3);

		assertThat(jdbc.queryForObject("select count(*) from notifications.notification where recipient_app_user_id = ?",
				Integer.class, userId)).isEqualTo(2);
	}

	@Test
	void theWorkerSchedulesThePurgeAndTheOutbox() {
		assertThat(context.getBeansOfType(ScheduledTaskHolder.class).values())
			.flatExtracting(ScheduledTaskHolder::getScheduledTasks)
			.extracting(task -> task.getTask().toString())
			.anyMatch(name -> name.contains("NotificationPurgeJob.run"))
			.anyMatch(name -> name.contains("EventPublicationJobs.resubmitStale"))
			.anyMatch(name -> name.contains("EventPublicationJobs.deleteOldCompleted"));
		context.getBean(NotificationPurgeJob.class).run();
	}

}
