package co.distrialdana.customers.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.customers.BusinessBranchDisabled;
import co.distrialdana.customers.BusinessBranchEnabled;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-CUS-006 y HU-CUS-007: la ficha del cliente dice qué cuenta y qué sucursal tiene, y el administrador deshabilita o
 * habilita la sucursal con un motivo. Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@RecordApplicationEvents
class CustomerBranchTests {

	private static final String CUSTOMERS = "/api/v1/customers/customers/";

	private static final String MINE = "/api/v1/customers/me/business-registration";

	private static final String CLOSED = "{\"reason\": \"La tienda cerró\", \"syncErp\": true}";

	private static final String ONLY_HERE = "{\"reason\": \"Cierre por remodelación\", \"syncErp\": false}";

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
	private ApplicationEvents events;

	@Autowired
	private JsonMapper json;

	private UUID admin;

	private String adminToken;

	private UUID owner;

	private String ownerToken;

	/** Las dos sucursales del negocio, cada una con su cliente del ERP. */
	private UUID closing;

	private UUID open;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		admin = user(UserType.INTERNAL);
		adminToken = token(admin, "admin");
		owner = user(UserType.CUSTOMER);
		ownerToken = token(owner, "customer");
		closing = customer();
		open = customer();
		UUID registration = jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name, business_name,
				  phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', ?, 'Comercializadora de Ejemplo', 'Tienda de Ejemplo', '3000000000',
				  'tienda@example.com', 'approved', ?, now()) returning business_registration_id""", UUID.class, owner,
				"9" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L) + "-1", admin);
		branch(registration, "Calle 1 # 2-3", closing);
		branch(registration, "Carrera 5 # 6-7", open);
	}

	private UUID user(UserType type) {
		return tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), type,
				"sucursal-" + UUID.randomUUID() + "@example.com")).getId());
	}

	private String token(UUID userId, String... roles) {
		return "Bearer " + testSessions.issue(userId, List.of(roles), clock.instant());
	}

	private UUID customer() {
		return jdbc.queryForObject("""
				insert into customers.customer (erp_code, business_name, agency_id) values (?, 'Tienda de Ejemplo', 1)
				returning customer_id""", UUID.class, "S-" + UUID.randomUUID().toString().substring(0, 8));
	}

	private void branch(UUID registration, String address, UUID customerId) {
		jdbc.update("""
				insert into customers.business_registration_branch (business_registration_id, address, municipality_id,
				  customer_id) values (?, ?, (select min(municipality_id) from locations.municipality), ?)""",
				registration, address, customerId);
	}

	private MvcTestResult get(String token, UUID customerId) {
		return mvc.get().uri(CUSTOMERS + customerId).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private MvcTestResult change(String token, UUID customerId, String action, String body) {
		return mvc.post()
			.uri(CUSTOMERS + customerId + "/branch/" + action)
			.header(HttpHeaders.AUTHORIZATION, token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	private JsonNode read(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	/** La sucursal de ese cliente, como la ve el dueño en Mi negocio. */
	private JsonNode mine(UUID customerId) {
		JsonNode registration = read(mvc.get().uri(MINE).header(HttpHeaders.AUTHORIZATION, ownerToken).exchange());
		return registration.get("branches")
			.valueStream()
			.filter(branch -> branch.get("customerId").asString().equals(customerId.toString()))
			.findFirst()
			.orElseThrow();
	}

	private List<String> erpChanges(UUID customerId) {
		return jdbc.queryForList("""
				select (changes -> 0 ->> 'field') || ': ' || (changes -> 0 ->> 'erpValue') || ' → '
				  || (changes -> 0 ->> 'newValue') from customers.erp_change
				where customer_id = ? order by erp_change_id""", String.class, customerId);
	}

	@Test
	void theAdministratorSeesTheAccountAndTheAdvisorOnlyTheBranch() {
		JsonNode seen = read(get(adminToken, closing));
		assertThat(seen.get("customerId").asString()).isEqualTo(closing.toString());
		assertThat(seen.get("account").get("userId").asString()).isEqualTo(owner.toString());
		assertThat(seen.get("account").get("branchCount").asInt()).isEqualTo(2);
		assertThat(seen.get("branch").get("disabled").asBoolean()).isFalse();

		// HU-CUS-006 CA5: el asesor no recibe la cuenta
		JsonNode advisor = read(get(token(user(UserType.INTERNAL), "sales_advisor"), closing));
		assertThat(advisor.has("account")).isFalse();
		assertThat(advisor.get("branch").get("disabled").asBoolean()).isFalse();
	}

	@Test
	void aCustomerWithoutAnAccountHasNothingToSuspendNorDisable() {
		UUID fromErp = customer();
		JsonNode seen = read(get(adminToken, fromErp));
		assertThat(seen.has("account")).isFalse();
		assertThat(seen.has("branch")).isFalse();
		assertThat(change(adminToken, fromErp, "disable", CLOSED)).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson().extractingPath("$.code").isEqualTo("branch_not_found");
		assertThat(change(adminToken, UUID.randomUUID(), "disable", CLOSED)).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson().extractingPath("$.code").isEqualTo("customer_not_found");

		// Con el registro retirado, la cuenta ya no es la de ese cliente
		jdbc.update("update customers.business_registration set status = 'revoked' where app_user_id = ?", owner);
		assertThat(read(get(adminToken, closing)).has("account")).isFalse();
		assertThat(change(adminToken, closing, "disable", CLOSED)).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void aDisabledBranchCannotReserveAndTheOtherStaysTheSame() {
		assertThat(change(adminToken, closing, "disable", CLOSED)).hasStatus(HttpStatus.NO_CONTENT);

		// CA1 y CA3: el cliente ve cuál y por qué, y la otra sigue igual
		JsonNode disabled = mine(closing);
		assertThat(disabled.get("canReserve").asBoolean()).isFalse();
		assertThat(disabled.get("disabled").asBoolean()).isTrue();
		assertThat(disabled.get("disabledReason").asString()).isEqualTo("La tienda cerró");
		assertThat(mine(open).get("canReserve").asBoolean()).isTrue();
		assertThat(mine(open).get("disabled").asBoolean()).isFalse();
		assertThat(read(get(adminToken, closing)).get("branch").get("disabledReason").asString())
			.isEqualTo("La tienda cerró");
		// Para avisar antes de deshabilitar la última
		JsonNode account = read(get(adminToken, open)).get("account");
		assertThat(account.get("branchCount").asInt()).isEqualTo(2);
		assertThat(account.get("enabledBranchCount").asInt()).isEqualTo(1);
		// El estado del ERP no cambia: lo cambia cartera con la lista (CA2)
		assertThat(read(get(adminToken, closing)).get("active").asBoolean()).isTrue();
		assertThat(erpChanges(closing)).containsExactly("active: true → false");
		assertThat(erpChanges(open)).isEmpty();

		assertThat(events.stream(BusinessBranchDisabled.class).filter(event -> event.userId().equals(owner)))
			.singleElement()
			.satisfies(event -> {
				assertThat(event.address()).isEqualTo("Calle 1 # 2-3");
				assertThat(event.reason()).isEqualTo("La tienda cerró");
			});
		assertThat(audits("business_registration_branch.disable")).isEqualTo(1);

		// Otra vez no hace nada: no se pierde el primer motivo
		assertThat(change(adminToken, closing, "disable", ONLY_HERE)).hasStatus(HttpStatus.CONFLICT)
			.bodyJson().extractingPath("$.code").isEqualTo("branch_status_unchanged");
		assertThat(mine(closing).get("disabledReason").asString()).isEqualTo("La tienda cerró");
	}

	@Test
	void aBranchThatOpensAgainCanReserve() {
		assertThat(change(adminToken, closing, "enable", ONLY_HERE)).hasStatus(HttpStatus.CONFLICT);
		assertThat(change(adminToken, closing, "disable", ONLY_HERE)).hasStatus(HttpStatus.NO_CONTENT);
		// Sin la casilla, al ERP no va nada
		assertThat(erpChanges(closing)).isEmpty();

		assertThat(change(adminToken, closing, "enable", "{\"reason\": \"Volvió a abrir\", \"syncErp\": true}"))
			.hasStatus(HttpStatus.NO_CONTENT);

		assertThat(mine(closing).get("canReserve").asBoolean()).isTrue();
		assertThat(mine(closing).get("disabled").asBoolean()).isFalse();
		// Al ERP nunca le llegó que estaba inactiva: no hay nada que cargar
		assertThat(erpChanges(closing)).isEmpty();
		assertThat(events.stream(BusinessBranchEnabled.class).filter(event -> event.userId().equals(owner))).hasSize(1);
		assertThat(audits("business_registration_branch.enable")).isEqualTo(1);
	}

	/** La lista no se edita: cada cambio agrega una línea, que parte de lo que dejó la anterior. */
	@Test
	void eachErpLineStartsFromWhatThePreviousOneLeft() {
		String opened = "{\"reason\": \"Volvió a abrir\", \"syncErp\": true}";
		assertThat(change(adminToken, closing, "disable", CLOSED)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(change(adminToken, closing, "enable", opened)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(erpChanges(closing)).containsExactly("active: true → false", "active: false → true");

		// Ya cargadas y con una importación posterior, vuelve a mandar lo que trae el ERP
		jdbc.update("update customers.erp_change set exported_at = now(), exported_by = ? where customer_id = ?", admin,
				closing);
		jdbc.update("""
				update customers.customer
				set is_active = false, deactivated_at = now(), synced_at = now() + interval '1 hour'
				where customer_id = ?""", closing);
		assertThat(change(adminToken, closing, "disable", ONLY_HERE)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(change(adminToken, closing, "enable", opened)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(erpChanges(closing)).hasSize(3).last().isEqualTo("active: false → true");
	}

	@Test
	void onlyTheAdministratorChangesItAndAlwaysWithAReason() {
		for (String role : List.of("sales_advisor", "billing")) {
			assertThat(change(token(user(UserType.INTERNAL), role), closing, "disable", CLOSED))
				.hasStatus(HttpStatus.FORBIDDEN);
		}
		assertThat(change(ownerToken, closing, "disable", CLOSED)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(change(adminToken, closing, "disable", "{\"reason\": \"  \", \"syncErp\": true}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(change(adminToken, closing, "disable", "{\"reason\": \"La tienda cerró\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(mine(closing).get("canReserve").asBoolean()).isTrue();
	}

	private Integer audits(String action) {
		return jdbc.queryForObject(
				"select count(*) from security.audit_log where module = 'customers' and action = ? and app_user_id = ?",
				Integer.class, action, admin);
	}

}
