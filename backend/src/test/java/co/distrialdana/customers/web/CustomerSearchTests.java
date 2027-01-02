package co.distrialdana.customers.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-CUS-001: el asesor y el administrador consultan los clientes con su agencia y su estado, sin poder cambiarlos. Todos
 * los datos son ficticios; cada prueba usa un prefijo propio en el nombre para no ver los clientes de las demás.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class CustomerSearchTests {

	private static final String CUSTOMERS = "/api/v1/customers/customers";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private TestSessions testSessions;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	@Autowired
	private JsonMapper json;

	private String advisor;

	/** Una palabra que solo existe en los clientes de esta prueba. */
	private String tag;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		advisor = token("sales_advisor");
		tag = "Prueba" + UUID.randomUUID().toString().substring(0, 8);
	}

	private String token(String... roles) {
		UUID userId = tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(),
				UserType.INTERNAL, "personal-" + UUID.randomUUID() + "@example.com")).getId());
		return "Bearer " + testSessions.issue(userId, List.of(roles), clock.instant());
	}

	private UUID customer(String erpCode, String businessName, int agencyId, boolean active) {
		return jdbc.queryForObject("""
				insert into customers.customer (erp_code, business_name, tax_id, agency_id, municipality_id, zone, address,
				                                is_active, deactivated_at)
				values (?, ?, '900111222-3', ?, null, 'Centro', 'Calle 1 # 2-3', ?, case when ? then null else now() end)
				returning customer_id""", UUID.class, erpCode, businessName, agencyId, active, active);
	}

	private static String code() {
		return "C-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
	}

	private MvcTestResult get(String token, String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private JsonNode read(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private List<String> names(JsonNode page) {
		return page.get("items").valueStream().map(item -> item.get("businessName").asString()).toList();
	}

	@Test
	void theAdvisorFindsACustomerByNameWithoutAccentsOrByCode() {
		String code = code();
		UUID id = customer(code, "Tienda Doña Ángela " + tag, 1, true);
		jdbc.update("""
				update customers.customer set municipality_id = (select m.municipality_id from locations.municipality m
				  join locations.department d using (department_id) where m.name = 'Neiva' and d.name = 'Huila')
				where customer_id = ?""", id);
		customer(code(), "Granero El Más Barato " + tag, 1, true);

		// CA1: por el nombre, sin importar tildes ni mayúsculas
		JsonNode byName = read(mvc.get().uri(CUSTOMERS).param("q", "dona ANGELA " + tag.toLowerCase())
			.header(HttpHeaders.AUTHORIZATION, advisor).exchange());
		assertThat(names(byName)).containsExactly("Tienda Doña Ángela " + tag);
		JsonNode found = byName.get("items").get(0);
		assertThat(found.get("erpCode").asString()).isEqualTo(code);
		assertThat(found.get("agencyId").asInt()).isEqualTo(1);
		assertThat(found.get("zone").asString()).isEqualTo("Centro");
		// El nombre del municipio, aunque ninguna agencia lo atienda
		assertThat(found.get("municipalityName").asString()).isEqualTo("Neiva, Huila");
		assertThat(found.get("active").asBoolean()).isTrue();
		assertThat(found.get("deliveryRejections").asInt()).isZero();
		assertThat(found.get("falseOrders").asInt()).isZero();
		assertThat(found.get("reservationsSuspended").asBoolean()).isFalse();

		// CA1: por el comienzo del código, sin importar mayúsculas
		assertThat(names(read(get(advisor, CUSTOMERS + "?q=" + code.toLowerCase()))))
			.containsExactly("Tienda Doña Ángela " + tag);
	}

	@Test
	void theAdvisorFindsACustomerByItsDocumentWithOrWithoutDotsAndDash() {
		String document = String.valueOf(800_000_000L + (long) (Math.random() * 99_999_999L));
		UUID id = customer(code(), "Droguería " + tag, 1, true);
		jdbc.update("update customers.customer set tax_id = ?, phone = '3000000000', email = 'drogueria@example.com' "
				+ "where customer_id = ?", document.substring(0, 3) + "." + document.substring(3, 6) + "."
						+ document.substring(6) + "-1", id);

		assertThat(names(read(get(advisor, CUSTOMERS + "?q=" + document)))).containsExactly("Droguería " + tag);
		assertThat(names(read(get(advisor, CUSTOMERS + "?q=" + document.substring(0, 3) + "." + document.substring(3, 6)))))
			.contains("Droguería " + tag);
		// El teléfono y el correo del ERP vienen en la ficha
		JsonNode found = read(get(advisor, CUSTOMERS + "/" + id));
		assertThat(found.get("phone").asString()).isEqualTo("3000000000");
		assertThat(found.get("email").asString()).isEqualTo("drogueria@example.com");
	}

	@Test
	void theListFiltersByAgencyAndStatusAndMarksTheInactive() {
		customer(code(), "Abarrotes " + tag, 1, true);
		customer(code(), "Bodega " + tag, 2, true);
		customer(code(), "Cacharrería " + tag, 1, false);

		// Por nombre, activos e inactivos juntos
		JsonNode all = read(get(advisor, CUSTOMERS + "?q=" + tag));
		assertThat(names(all)).containsExactly("Abarrotes " + tag, "Bodega " + tag, "Cacharrería " + tag);
		// CA2: el inactivo sale marcado
		assertThat(all.get("items").get(2).get("active").asBoolean()).isFalse();
		assertThat(all.get("page").get("totalElements").asLong()).isEqualTo(3);

		assertThat(names(read(get(advisor, CUSTOMERS + "?q=" + tag + "&agencyId=1"))))
			.containsExactly("Abarrotes " + tag, "Cacharrería " + tag);
		assertThat(names(read(get(advisor, CUSTOMERS + "?q=" + tag + "&active=false"))))
			.containsExactly("Cacharrería " + tag);
		assertThat(names(read(get(advisor, CUSTOMERS + "?q=" + tag + "&sort=businessName,desc"))))
			.containsExactly("Cacharrería " + tag, "Bodega " + tag, "Abarrotes " + tag);
		assertThat(read(get(advisor, CUSTOMERS + "?q=" + tag + "&size=2")).get("page").get("totalPages").asInt())
			.isEqualTo(2);
	}

	@Test
	void theCustomerShowsItsIncidentsAndSuspension() {
		UUID id = customer(code(), "Minimercado " + tag, 1, true);
		jdbc.update("""
				insert into customers.customer_incident (customer_id, incident_type, source_module, source_id, source_event_id)
				values (?, 'false_order', 'quotes', ?, ?), (?, 'false_order', 'quotes', ?, ?),
				       (?, 'delivery_rejection', 'quotes', ?, ?)""", id, UUID.randomUUID(), UUID.randomUUID(), id,
				UUID.randomUUID(), UUID.randomUUID(), id, UUID.randomUUID(), UUID.randomUUID());
		jdbc.update("insert into customers.customer_reservation_suspension (customer_id, reason) values (?, 'Prueba')",
				id);

		JsonNode customer = read(get(token("admin"), CUSTOMERS + "/" + id));
		assertThat(customer.get("businessName").asString()).isEqualTo("Minimercado " + tag);
		assertThat(customer.get("falseOrders").asInt()).isEqualTo(2);
		assertThat(customer.get("deliveryRejections").asInt()).isEqualTo(1);
		assertThat(customer.get("reservationsSuspended").asBoolean()).isTrue();

		assertThat(get(advisor, CUSTOMERS + "/" + UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void theMarketingCoordinatorSeesTheCustomerWithoutItsIncidentsNorItsAccount() {
		String coordinator = token("marketing_coordinator");
		UUID id = customer(code(), "Surtidora " + tag, 1, true);
		jdbc.update("insert into customers.customer_reservation_suspension (customer_id, reason) values (?, 'Prueba')",
				id);

		JsonNode listed = read(get(coordinator, CUSTOMERS + "?q=" + tag)).get("items").get(0);
		JsonNode detail = read(get(coordinator, CUSTOMERS + "/" + id));
		for (JsonNode customer : List.of(listed, detail)) {
			assertThat(customer.get("businessName").asString()).isEqualTo("Surtidora " + tag);
			for (String hidden : List.of("deliveryRejections", "falseOrders", "reservationsSuspended", "account")) {
				assertThat(customer.has(hidden)).as(hidden).isFalse();
			}
		}
		assertThat(get(coordinator, CUSTOMERS + "/" + id + "/incidents")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(coordinator, CUSTOMERS + "/" + id + "/reservation-suspensions")).hasStatus(HttpStatus.FORBIDDEN);
		// Con otro rol que sí las ve, las ve
		UUID both = tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(),
				UserType.INTERNAL, "personal-" + UUID.randomUUID() + "@example.com")).getId());
		String advisorToo = "Bearer "
				+ testSessions.issue(both, List.of("marketing_coordinator", "sales_advisor"), clock.instant());
		assertThat(read(get(advisorToo, CUSTOMERS + "/" + id)).get("reservationsSuspended").asBoolean()).isTrue();
	}

	@Test
	void onlyTheStaffThatServesCustomersSeesThem() {
		UUID id = customer(code(), "Surtidora " + tag, 1, true);

		assertThat(get(token("billing"), CUSTOMERS)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(token("customer"), CUSTOMERS + "/" + id)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(advisor, CUSTOMERS + "?sort=taxId,asc")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(get(advisor, CUSTOMERS + "?size=0")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(get(advisor, CUSTOMERS + "?q=" + "x".repeat(101))).hasStatus(HttpStatus.BAD_REQUEST);
		// Un % o un _ se buscan tal cual, no como comodín
		assertThat(read(mvc.get().uri(CUSTOMERS).param("q", tag.substring(0, 6) + "%" + tag.substring(7))
			.header(HttpHeaders.AUTHORIZATION, advisor).exchange()).get("items")).isEmpty();
		// CA3: los datos vienen del ERP; el contrato no tiene cómo cambiarlos (ContractRoutesTests lo cuida)
	}

}
