package co.distrialdana.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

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
import co.distrialdana.customers.BusinessRegistrationApproved;
import co.distrialdana.customers.BusinessRegistrationRejected;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

/** HU-CUS-002 CA9 y CA10: al cliente le llega el aviso cuando aprueban o rechazan el registro de su negocio. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class CustomersNoticesTests {

	@Autowired
	private AppUserRepository users;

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

	private UUID customer() {
		return tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.CUSTOMER,
				"aviso-negocio-" + UUID.randomUUID() + "@example.com")).getId());
	}

	private List<String> bodies(UUID userId, String type) {
		return jdbc.queryForList("""
				select n.body from notifications.notification n
				join notifications.notification_type t using (notification_type_id)
				where n.recipient_app_user_id = ? and t.code = ?
				""", String.class, userId, type);
	}

	@Test
	void anApprovedBusinessCanBuy() {
		UUID user = customer();
		tx.executeWithoutResult(t -> events.publishEvent(BusinessRegistrationApproved.of(UUID.randomUUID(), user,
				UUID.randomUUID(), "Tienda de Ejemplo")));

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(bodies(user, "business_registration_approved"))
				.containsExactly("Ya revisamos Tienda de Ejemplo: desde ahora puedes armar tu carrito y pedir cotizaciones."));
	}

	@Test
	void aRejectedBusinessGetsTheReason() {
		UUID user = customer();
		tx.executeWithoutResult(t -> events.publishEvent(BusinessRegistrationRejected.of(UUID.randomUUID(), user,
				UUID.randomUUID(), "Tienda de Ejemplo", "El documento no corresponde al negocio", false)));

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(bodies(user, "business_registration_rejected")).containsExactly(
					"No pudimos aprobar Tienda de Ejemplo. Motivo: El documento no corresponde al negocio. "
							+ "Si crees que es un error, escríbenos desde Contacto."));
	}

}
