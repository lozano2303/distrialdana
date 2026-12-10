package co.distrialdana.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.AccountLocked;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.UserRole;
import co.distrialdana.security.persistence.UserRoleRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import co.distrialdana.security.service.RoleAssignmentService;

/** Los eventos de Security llegan por el Outbox y se vuelven avisos, después de confirmar el cambio. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class SecurityNoticesTests {

	@Autowired
	private RoleAssignmentService roles;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private RoleRepository roleCatalog;

	@Autowired
	private UserRoleRepository userRoles;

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

	private UUID internalUser(String role) {
		return tx.execute(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.INTERNAL,
					"avisos-" + UUID.randomUUID() + "@example.com"));
			userRoles.save(new UserRole(user, roleCatalog.findByCode(role).orElseThrow(), null));
			return user.getId();
		});
	}

	private String body(UUID userId, String type) {
		List<String> bodies = jdbc.queryForList("""
				select n.body from notifications.notification n
				join notifications.notification_type t using (notification_type_id)
				where n.recipient_app_user_id = ? and t.code = ?
				""", String.class, userId, type);
		return bodies.isEmpty() ? null : bodies.getFirst();
	}

	@Test
	void changingRolesLeavesANotice() {
		UUID admin = internalUser("admin");
		UUID advisor = internalUser("billing");

		roles.replaceRoles(admin, advisor, List.of("sales_advisor"), null, InetAddress.ofLiteral("127.0.0.1"));

		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(body(advisor, "roles_changed"))
			.isEqualTo("Ahora tienes el rol Asesor comercial. Ya no tienes el rol Facturación. "
					+ "Lo verás completo en unos minutos o al volver a entrar."));
		// El Outbox lo dio por terminado
		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(jdbc.queryForObject("""
					select count(*) from platform.event_publication
					where event_type like '%UserRolesChanged' and completion_date is null
					""", Integer.class)).isZero());
	}

	@Test
	void aLockedAccountGetsItsTimeInColombianHours() {
		UUID user = internalUser("billing");
		AccountLocked event = AccountLocked.of(user, Instant.parse("2026-11-27T20:45:00Z"));

		tx.executeWithoutResult(t -> events.publishEvent(event));

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(body(user, "account_locked")).contains("hasta el 27 de noviembre, 3:45"));
		// Si el Outbox lo entrega otra vez, no se repite
		tx.executeWithoutResult(t -> events.publishEvent(event));
		await().pollDelay(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(jdbc.queryForObject(
					"select count(*) from notifications.notification where recipient_app_user_id = ?", Integer.class,
					user)).isEqualTo(1));
	}

	@Test
	void roleChangesReadLikeASentence() {
		assertThat(SecurityNotices.describe(List.of("Asesor comercial", "Mercaderista", "Tesorería"), List.of()))
			.isEqualTo("Ahora tienes los roles Asesor comercial, Mercaderista y Tesorería.");
		assertThat(SecurityNotices.describe(List.of(), List.of("Facturación", "Tesorería")))
			.isEqualTo("Ya no tienes los roles Facturación y Tesorería.");
		assertThat(NotificationService.render("Hola {{nombre}}, {{falta}}fin", java.util.Map.of("nombre", "$Ana\\")))
			.isEqualTo("Hola $Ana\\, fin");
	}

	@Test
	void aSessionClosedForFailedReauthSaysSoAndGoesByEmail() {
		UUID user = internalUser("billing");
		var event = co.distrialdana.security.SessionClosedAfterFailedReauth.of(user, "Chrome en Windows",
				Instant.parse("2026-11-27T20:45:00Z"));

		tx.executeWithoutResult(t -> events.publishEvent(event));

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(body(user, "session_closed_reauth_failed")).contains("Chrome en Windows")
				.contains("hasta el 27 de noviembre, 3:45"));
		assertThat(jdbc.queryForObject("select sends_email from notifications.notification_type where code = ?",
				Boolean.class, "session_closed_reauth_failed")).isTrue();
		assertThat(body(user, "account_locked")).isNull();
	}

}
