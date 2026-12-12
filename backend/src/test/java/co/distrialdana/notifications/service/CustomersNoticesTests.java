package co.distrialdana.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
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
import co.distrialdana.customers.BusinessBranchDisabled;
import co.distrialdana.customers.BusinessBranchEnabled;
import co.distrialdana.customers.BusinessChangeApproved;
import co.distrialdana.customers.BusinessChangeRejected;
import co.distrialdana.customers.BusinessChangeSentToCredit;
import co.distrialdana.customers.BusinessChangeSubmitted;
import co.distrialdana.customers.BusinessRegistrationApproved;
import co.distrialdana.customers.BusinessRegistrationRejected;
import co.distrialdana.customers.BusinessRegistrationSubmitted;
import co.distrialdana.customers.NewCustomerSentToCredit;
import co.distrialdana.customers.QuickReviewRequested;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

/**
 * HU-CUS-002 CA9 y CA10: al cliente le llega el aviso cuando aprueban o rechazan el registro de su negocio. Q-054: al
 * personal de la agencia le llegan el registro nuevo y la verificación rápida, y a cartera el cliente nuevo.
 */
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

	/** Una cuenta interna con sus roles en la base, que es de donde salen los destinatarios. */
	private UUID staff(String... roles) {
		UUID id = tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.INTERNAL,
				"aviso-personal-" + UUID.randomUUID() + "@example.com")).getId());
		for (String role : roles) {
			jdbc.update("insert into security.user_role (app_user_id, role_id) select ?, role_id from security.role where code = ?",
					id, role);
		}
		return id;
	}

	/** Una agencia que atiende un municipio que nadie más atiende; devuelve {agencia, municipio}. */
	private int[] agencyWithMunicipality() {
		int municipality = jdbc.queryForObject("""
				select m.municipality_id from locations.municipality m
				where not exists (select 1 from locations.agency_coverage c where c.municipality_id = m.municipality_id)
				order by random() limit 1""", Integer.class);
		int agency = jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id) values (?, ?) returning agency_id""", Integer.class,
				"Agencia Ficticia " + UUID.randomUUID(), municipality);
		jdbc.update("insert into locations.agency_coverage (agency_id, municipality_id) values (?, ?)", agency,
				municipality);
		return new int[] { agency, municipality };
	}

	private void assign(UUID userId, int agencyId) {
		jdbc.update("insert into locations.agency_staff (app_user_id, agency_id) values (?, ?)", userId, agencyId);
	}

	@Test
	void theStaffOfTheAgencyHearsAboutAQuickReview() {
		int[] mine = agencyWithMunicipality();
		int[] other = agencyWithMunicipality();
		UUID advisor = staff("sales_advisor");
		assign(advisor, mine[0]);
		UUID otherAdvisor = staff("sales_advisor");
		assign(otherAdvisor, other[0]);
		UUID headquartersAdmin = staff("admin");
		UUID billingOfMyAgency = staff("billing");
		assign(billingOfMyAgency, mine[0]);
		UUID registration = UUID.randomUUID();

		tx.executeWithoutResult(t -> events.publishEvent(QuickReviewRequested.of(registration, customer(),
				"Tienda de Ejemplo", Set.of(mine[1]))));

		String expected = "Tienda de Ejemplo quiere comprar ya: revisa su registro.";
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(bodies(advisor, "quick_review_requested")).containsExactly(expected);
			// Quien no tiene agencia recibe los de todas
			assertThat(bodies(headquartersAdmin, "quick_review_requested")).contains(expected);
		});
		assertThat(bodies(otherAdvisor, "quick_review_requested")).isEmpty();
		assertThat(bodies(billingOfMyAgency, "quick_review_requested")).isEmpty();
		assertThat(jdbc.queryForObject("""
				select link_path from notifications.notification n
				join notifications.notification_type t using (notification_type_id)
				where n.recipient_app_user_id = ? and t.code = 'quick_review_requested'""", String.class, advisor))
			.isEqualTo("/panel/clientes/registros/" + registration);
	}

	@Test
	void theStaffOfTheAgencyHearsAboutANewRegistration() {
		int[] mine = agencyWithMunicipality();
		UUID advisor = staff("sales_advisor");
		assign(advisor, mine[0]);

		tx.executeWithoutResult(t -> events.publishEvent(BusinessRegistrationSubmitted.of(UUID.randomUUID(), customer(),
				"Granero de Ejemplo", Set.of(mine[1]))));

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(bodies(advisor, "business_registration_submitted"))
				.containsExactly("Granero de Ejemplo registró su negocio y espera la revisión."));
	}

	@Test
	void creditHearsAboutANewCustomerToCreate() {
		UUID credit = staff("billing");
		UUID advisor = staff("sales_advisor");

		tx.executeWithoutResult(t -> events.publishEvent(NewCustomerSentToCredit.of(UUID.randomUUID(), customer(),
				"Minimercado de Ejemplo", advisor)));

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(bodies(credit, "new_customer_sent_to_credit"))
				.contains("Minimercado de Ejemplo no está en el ERP: créalo allá, anota el código y apruébalo."));
		assertThat(bodies(advisor, "new_customer_sent_to_credit")).isEmpty();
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

	@Test
	void theOwnerHearsWhyABranchWasDisabledAndWhenItIsBack() {
		UUID user = customer();
		tx.executeWithoutResult(t -> {
			events.publishEvent(BusinessBranchDisabled.of(UUID.randomUUID(), user, UUID.randomUUID(), "Calle 1 # 2-3",
					"La tienda cerró."));
			events.publishEvent(BusinessBranchEnabled.of(UUID.randomUUID(), user, UUID.randomUUID(), "Calle 1 # 2-3"));
		});

		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(bodies(user, "business_branch_disabled")).containsExactly(
					"Ya no puedes pedir desde Calle 1 # 2-3. Motivo: La tienda cerró. Si crees que es un error, escríbele a tu asesor.");
			assertThat(bodies(user, "business_branch_enabled"))
				.containsExactly("Habilitamos Calle 1 # 2-3: ya puedes pedir desde ella.");
		});
	}

	@Test
	void theStaffHearsAboutABusinessChange() {
		int[] mine = agencyWithMunicipality();
		UUID advisor = staff("sales_advisor");
		assign(advisor, mine[0]);
		UUID otherAdvisor = staff("sales_advisor");
		assign(otherAdvisor, agencyWithMunicipality()[0]);
		UUID credit = staff("billing");
		UUID change = UUID.randomUUID();

		tx.executeWithoutResult(t -> {
			events.publishEvent(BusinessChangeSubmitted.of(change, UUID.randomUUID(), customer(), "Tienda de Ejemplo",
					Set.of(mine[1])));
			events.publishEvent(BusinessChangeSentToCredit.of(change, UUID.randomUUID(), customer(), "Tienda de Ejemplo",
					advisor));
		});

		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(bodies(advisor, "business_change_submitted"))
				.containsExactly("Tienda de Ejemplo pidió un cambio de su negocio y espera la revisión.");
			assertThat(bodies(credit, "business_change_sent_to_credit")).contains(
					"Tienda de Ejemplo agregó una sucursal que no está en el ERP: créala allá, anota el código y apruébala.");
		});
		assertThat(bodies(otherAdvisor, "business_change_submitted")).isEmpty();
		assertThat(bodies(advisor, "business_change_sent_to_credit")).isEmpty();
		assertThat(jdbc.queryForObject("""
				select link_path from notifications.notification n
				join notifications.notification_type t using (notification_type_id)
				where n.recipient_app_user_id = ? and t.code = 'business_change_submitted'""", String.class, advisor))
			.isEqualTo("/panel/clientes/registros/cambios/" + change);
	}

	@Test
	void theOwnerHearsWhatHappenedToTheChange() {
		UUID user = customer();
		tx.executeWithoutResult(t -> {
			events.publishEvent(BusinessChangeApproved.of(UUID.randomUUID(), UUID.randomUUID(), user, UUID.randomUUID(),
					"main_info", null));
			events.publishEvent(BusinessChangeApproved.of(UUID.randomUUID(), UUID.randomUUID(), user, UUID.randomUUID(),
					"branch_update", "Calle 4 # 5-6"));
			events.publishEvent(BusinessChangeApproved.of(UUID.randomUUID(), UUID.randomUUID(), user, UUID.randomUUID(),
					"new_branch", "Calle 10 # 1-1"));
			events.publishEvent(BusinessChangeRejected.of(UUID.randomUUID(), UUID.randomUUID(), user, UUID.randomUUID(),
					"branch_update", "Calle 7 # 8-9", "Esa dirección no existe."));
		});

		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(bodies(user, "business_change_approved")).containsExactlyInAnyOrder(
					"Ya quedaron la razón social y el nombre que pediste.",
					"Actualizamos los datos de tu sucursal Calle 4 # 5-6.",
					"Agregamos tu sucursal Calle 10 # 1-1.");
			assertThat(bodies(user, "business_change_rejected")).containsExactly(
					"No cambiamos los datos de tu sucursal a Calle 7 # 8-9. Motivo: Esa dirección no existe. "
							+ "Si crees que es un error, escríbele a tu asesor.");
		});
	}

}
