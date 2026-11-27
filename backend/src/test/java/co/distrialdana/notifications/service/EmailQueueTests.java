package co.distrialdana.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.AccountLocked;
import co.distrialdana.security.PasswordChanged;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.UserRolesChanged;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

/** HU-NOT-001 CA2: los avisos que van por correo se encolan con el aviso y el worker los envía con reintentos. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class, EmailQueueTests.FakeProvider.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class EmailQueueTests {

	/** Un proveedor que guarda lo que "envía" y falla con las direcciones que se le digan. */
	@TestConfiguration(proxyBeanMethods = false)
	static class FakeProvider {

		static final List<EmailProvider.OutgoingEmail> SENT = new CopyOnWriteArrayList<>();

		static final Set<String> FAILING = ConcurrentHashMap.newKeySet();

		@Bean
		@Primary
		EmailProvider fakeEmailProvider() {
			return email -> {
				if (FAILING.contains(email.to())) {
					throw new MailSendException("550 rechazado: " + email.to() + " no existe");
				}
				SENT.add(email);
				return "<" + UUID.randomUUID() + "@prueba>";
			};
		}

	}

	@Autowired
	private EmailDispatcher dispatcher;

	@Autowired
	private NotificationPurge purge;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserProfileRepository profiles;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private ApplicationEventPublisher events;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
	}

	private record Account(UUID id, String email) {
	}

	private Account account(String firstName) {
		String email = "correo-" + UUID.randomUUID() + "@example.com";
		UUID id = tx.execute(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.INTERNAL, email));
			if (firstName != null) {
				profiles.save(new UserProfile(user, firstName, "Prueba"));
			}
			return user.getId();
		});
		return new Account(id, email);
	}

	private void publish(Object event) {
		tx.executeWithoutResult(t -> events.publishEvent(event));
	}

	private Map<String, Object> email(UUID userId) {
		await().atMost(Duration.ofSeconds(10))
			.until(() -> count("select count(*) from notifications.email_delivery where recipient_app_user_id = ?",
					userId) > 0);
		return jdbc.queryForMap("""
				select status::text as status, recipient_email::text as recipient_email, subject, body, attempts::int as attempts, next_attempt_at, last_error,
				  provider_message_id, sent_at, notification_id
				from notifications.email_delivery where recipient_app_user_id = ?
				""", userId);
	}

	private int count(String sql, Object... args) {
		Integer value = jdbc.queryForObject(sql, Integer.class, args);
		return value == null ? 0 : value;
	}

	@Test
	void aLockedAccountGetsAnEmailOnceEvenIfTheEventArrivesTwice() {
		Account laura = account("Laura");
		AccountLocked event = AccountLocked.of(laura.id(), Instant.parse("2026-11-27T20:45:00Z"));

		publish(event);
		Map<String, Object> email = email(laura.id());

		assertThat(email.get("status")).isEqualTo("pending");
		assertThat(email.get("recipient_email")).isEqualTo(laura.email());
		assertThat(email.get("subject")).isEqualTo("Tu cuenta se bloqueó");
		assertThat((String) email.get("body")).startsWith("Hola Laura:\n\n").contains("hasta el 27 de noviembre, 3:45");
		assertThat(email.get("notification_id")).isNotNull();

		publish(event);
		await().pollDelay(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(
					count("select count(*) from notifications.email_delivery where recipient_app_user_id = ?", laura.id()))
				.isEqualTo(1));
	}

	@Test
	void theWorkerSendsThePendingEmails() {
		Account pedro = account(null);
		publish(PasswordChanged.of(pedro.id(), clock.instant()));
		assertThat((String) email(pedro.id()).get("body")).startsWith("Hola:\n\nLa contraseña de tu cuenta");

		assertThat(dispatcher.run()).isPresent();

		Map<String, Object> email = email(pedro.id());
		assertThat(email.get("status")).isEqualTo("sent");
		assertThat(email.get("attempts")).isEqualTo(1);
		assertThat(email.get("sent_at")).isNotNull();
		assertThat((String) email.get("provider_message_id")).endsWith("@prueba>");
		assertThat(FakeProvider.SENT).anyMatch(sent -> sent.to().equals(pedro.email()));
	}

	@Test
	void eachRetryWaitsLongerAndTheFifthFailureGivesUp() {
		Account ana = account("Ana");
		FakeProvider.FAILING.add(ana.email());
		publish(AccountLocked.of(ana.id(), clock.instant().plusSeconds(900)));
		email(ana.id());

		dispatcher.run();
		Map<String, Object> first = email(ana.id());
		assertThat(first.get("status")).isEqualTo("pending");
		assertThat(first.get("attempts")).isEqualTo(1);
		assertThat(((Timestamp) first.get("next_attempt_at")).toInstant())
			.isCloseTo(clock.instant().plus(Duration.ofMinutes(1)), within());
		// El error queda sin la dirección
		assertThat((String) first.get("last_error")).isEqualTo("MailSendException: 550 rechazado: [correo] no existe");

		// Antes de su turno no se intenta otra vez
		dispatcher.run();
		assertThat(email(ana.id()).get("attempts")).isEqualTo(1);

		for (Duration wait : EmailDispatcher.BACKOFF) {
			clock.advance(wait.plusSeconds(1));
			dispatcher.run();
		}
		Map<String, Object> last = email(ana.id());
		assertThat(last.get("status")).isEqualTo("failed");
		assertThat(last.get("attempts")).isEqualTo(EmailDispatcher.MAX_ATTEMPTS);
		assertThat(last.get("next_attempt_at")).isNull();
		FakeProvider.FAILING.remove(ana.email());
	}

	@Test
	void anEmailLeftHalfSentGoesBackToTheQueue() {
		Account luis = account("Luis");
		publish(AccountLocked.of(luis.id(), clock.instant().plusSeconds(900)));
		email(luis.id());
		jdbc.update("""
				update notifications.email_delivery set status = 'sending', updated_at = ?
				where recipient_app_user_id = ?
				""", Timestamp.from(clock.instant().minus(Duration.ofMinutes(11))), luis.id());

		dispatcher.run();

		assertThat(email(luis.id()).get("status")).isEqualTo("sent");
	}

	@Test
	void anAccountThatBecameInactiveIsNotWritten() {
		Account sofia = account("Sofía");
		publish(AccountLocked.of(sofia.id(), clock.instant().plusSeconds(900)));
		email(sofia.id());
		tx.executeWithoutResult(t -> users.findById(sofia.id())
			.orElseThrow()
			.changeStatus(statuses.findByCode("inactive").orElseThrow()));

		dispatcher.run();

		assertThat(email(sofia.id()).get("status")).isEqualTo("cancelled");
		assertThat(FakeProvider.SENT).noneMatch(sent -> sent.to().equals(sofia.email()));
	}

	@Test
	void roleChangesStayInTheBell() {
		Account mario = account("Mario");
		publish(UserRolesChanged.of(mario.id(), List.of("Mercaderista"), List.of()));

		await().atMost(Duration.ofSeconds(10))
			.until(() -> count("select count(*) from notifications.notification where recipient_app_user_id = ?",
					mario.id()) == 1);
		assertThat(count("select count(*) from notifications.email_delivery where recipient_app_user_id = ?",
				mario.id())).isZero();
	}

	@Test
	void thePurgeDeletesOldFinishedEmailsButNeverPendingOnes() {
		Account old = account("Rosa");
		publish(AccountLocked.of(old.id(), clock.instant().plusSeconds(900)));
		email(old.id());
		dispatcher.run();
		Account waiting = account("Rosa");
		publish(AccountLocked.of(waiting.id(), clock.instant().plusSeconds(900)));
		email(waiting.id());
		jdbc.update("update notifications.email_delivery set updated_at = ?, created_at = ? where recipient_app_user_id in (?, ?)",
				Timestamp.from(clock.instant().minus(Duration.ofDays(91))),
				Timestamp.from(clock.instant().minus(Duration.ofDays(91))), old.id(), waiting.id());

		purge.run();

		assertThat(count("select count(*) from notifications.email_delivery where recipient_app_user_id = ?", old.id()))
			.isZero();
		assertThat(email(waiting.id()).get("status")).isEqualTo("pending");
	}

	@Test
	void errorsNeverKeepAnAddress() {
		assertThat(EmailDispatcher.describe(new MailSendException("falló", new IllegalStateException(
				"550 5.1.1 <ana.perez+x@correo.example.co>: Recipient address rejected"))))
			.isEqualTo("IllegalStateException: 550 5.1.1 <[correo]>: Recipient address rejected");
	}

	private static org.assertj.core.data.TemporalUnitOffset within() {
		return org.assertj.core.api.Assertions.within(1, java.time.temporal.ChronoUnit.SECONDS);
	}

}
