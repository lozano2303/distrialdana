package co.distrialdana.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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
import co.distrialdana.quotes.QuoteRequested;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

/** HU-QUO-002: a los asesores de la agencia, y a los que no tienen agencia, les llega la solicitud nueva. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class QuotesNoticesTests {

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

	private UUID staff(String role, Integer agencyId) {
		UUID id = tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.INTERNAL,
				"aviso-cotizacion-" + UUID.randomUUID() + "@example.com")).getId());
		jdbc.update("insert into security.user_role (app_user_id, role_id) select ?, role_id from security.role where code = ?",
				id, role);
		if (agencyId != null) {
			jdbc.update("insert into locations.agency_staff (app_user_id, agency_id) values (?, ?)", id, agencyId);
		}
		return id;
	}

	private int agency() {
		return jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id)
				values (?, (select min(municipality_id) from locations.municipality)) returning agency_id""", Integer.class,
				"Agencia Ficticia " + UUID.randomUUID());
	}

	private List<Map<String, Object>> notices(UUID userId) {
		return jdbc.queryForList("""
				select n.body, n.link_path from notifications.notification n
				join notifications.notification_type t using (notification_type_id)
				where n.recipient_app_user_id = ? and t.code = 'quote_requested'""", userId);
	}

	@Test
	void theAdvisorsOfTheAgencyHearAboutANewRequestOnlyOnce() {
		int agency = agency();
		UUID mine = staff("sales_advisor", agency);
		UUID headquarters = staff("sales_advisor", null);
		UUID otherAgency = staff("sales_advisor", agency());
		UUID admin = staff("admin", null);
		QuoteRequested event = new QuoteRequested(UUID.randomUUID(), UUID.randomUUID(), "COT-2026-000124", agency,
				"Tienda de Ejemplo", 3);

		tx.executeWithoutResult(t -> events.publishEvent(event));
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(notices(mine)).hasSize(1);
			assertThat(notices(headquarters)).hasSize(1);
		});
		// El Outbox puede entregarlo otra vez
		tx.executeWithoutResult(t -> events.publishEvent(event));
		UUID another = UUID.randomUUID();
		tx.executeWithoutResult(t -> events.publishEvent(
				new QuoteRequested(another, UUID.randomUUID(), "COT-2026-000125", agency, "Tienda de Ejemplo", 1)));
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(notices(mine)).hasSize(2));

		assertThat(notices(mine)).extracting(notice -> notice.get("body"))
			.containsExactlyInAnyOrder("Hay una solicitud nueva: COT-2026-000124 de Tienda de Ejemplo, 3 cajas.",
					"Hay una solicitud nueva: COT-2026-000125 de Tienda de Ejemplo, 1 caja.");
		assertThat(notices(mine)).allSatisfy(notice -> assertThat(notice.get("link_path")).isNull());
		assertThat(notices(otherAgency)).isEmpty();
		assertThat(notices(admin)).isEmpty();
	}

}
