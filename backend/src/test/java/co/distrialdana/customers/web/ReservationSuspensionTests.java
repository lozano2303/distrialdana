package co.distrialdana.customers.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.customers.CustomerAccounts;
import co.distrialdana.customers.CustomerIncidents;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-CUS-003: a las 3 posibles órdenes falsas en 90 días se suspenden las reservas de todo el negocio, y el
 * administrador las levanta (12-ux-ui/reservation-suspension.md). Cada prueba arma su negocio, con dos sucursales en dos
 * agencias. Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class ReservationSuspensionTests {

	private static final String CUSTOMERS = "/api/v1/customers/customers/";

	private static final String MINE = "/api/v1/customers/me/business-registration";

	private static final String REASON = "3 cancelaciones por posible orden falsa en 90 días";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private TestSessions testSessions;

	@Autowired
	private MutableClock clock;

	@Autowired
	private JsonMapper json;

	@Autowired
	private CustomerIncidents incidents;

	@Autowired
	private CustomerAccounts accounts;

	private int northAgency;

	private int southAgency;

	private UUID owner;

	private UUID registration;

	/** Las dos sucursales del negocio. */
	private UUID north;

	private UUID south;

	private UUID advisor;

	private UUID admin;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		northAgency = agency();
		southAgency = agency();
		owner = user("customer", "Carlos");
		registration = registration(owner);
		north = branch(registration, "Calle 1 # 2-3", northAgency);
		south = branch(registration, "Carrera 5 # 6-7", southAgency);
		advisor = staff("sales_advisor", "Laura", northAgency);
		admin = staff("admin", "Marta", northAgency);
	}

	// ------------------------------------------------------------------ ayudantes

	private int agency() {
		return jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id)
				values (?, (select min(municipality_id) from locations.municipality)) returning agency_id""", Integer.class,
				"Agencia Ficticia " + UUID.randomUUID());
	}

	private UUID user(String role, String firstName) {
		UUID id = jdbc.queryForObject("""
				insert into security.app_user (user_status_id, user_type, email)
				values ((select user_status_id from security.user_status where code = 'active'),
				  cast(? as security.user_type_enum), ?) returning app_user_id""", UUID.class,
				role.equals("customer") ? "customer" : "internal", "reservas-" + UUID.randomUUID() + "@example.com");
		jdbc.update("insert into security.user_profile (app_user_id, first_name, last_name) values (?, ?, 'Ficticia')",
				id, firstName);
		jdbc.update("insert into security.user_role (app_user_id, role_id) select ?, role_id from security.role where code = ?",
				id, role);
		return id;
	}

	private UUID staff(String role, String firstName, int agencyId) {
		UUID id = user(role, firstName);
		jdbc.update("insert into locations.agency_staff (app_user_id, agency_id) values (?, ?)", id, agencyId);
		return id;
	}

	private UUID registration(UUID userId) {
		return jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name, business_name,
				  phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', ?, 'Comercializadora de Ejemplo', 'Tienda de Ejemplo', '3000000000',
				  'tienda@example.com', 'approved', ?, now()) returning business_registration_id""", UUID.class, userId,
				"6" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L) + "-1", UUID.randomUUID());
	}

	private UUID erpCustomer(int agencyId) {
		return jdbc.queryForObject("""
				insert into customers.customer (erp_code, business_name, agency_id) values (?, 'Tienda de Ejemplo', ?)
				returning customer_id""", UUID.class, "R-" + UUID.randomUUID().toString().substring(0, 8), agencyId);
	}

	private UUID branch(UUID registrationId, String address, int agencyId) {
		UUID customerId = erpCustomer(agencyId);
		jdbc.update("""
				insert into customers.business_registration_branch (business_registration_id, address, municipality_id,
				  customer_id) values (?, ?, (select min(municipality_id) from locations.municipality), ?)""",
				registrationId, address, customerId);
		return customerId;
	}

	private String token(UUID userId, String role) {
		return "Bearer " + testSessions.issue(userId, List.of(role), Instant.now());
	}

	/** Una posible orden falsa, y pasa un minuto. */
	private UUID falseOrder(UUID customerId) {
		UUID quoteId = UUID.randomUUID();
		incidents.addFalseOrder(customerId, "quotes", quoteId, UUID.randomUUID(), "No contesta", advisor);
		clock.advance(Duration.ofMinutes(1));
		return quoteId;
	}

	private void suspend() {
		falseOrder(north);
		falseOrder(north);
		falseOrder(south);
		assertThat(active()).isEqualTo(1);
	}

	/** Las suspensiones activas del negocio. */
	private int active() {
		return jdbc.queryForObject("""
				select count(*) from customers.customer_reservation_suspension
				where lifted_at is null and customer_id in (?, ?)""", Integer.class, north, south);
	}

	private boolean canReserve() {
		List<Boolean> each = accounts.branches(owner).stream().map(CustomerAccounts.Branch::canReserve).toList();
		assertThat(each).as("todas las sucursales igual").containsOnly(each.getFirst());
		return each.getFirst();
	}

	private MvcTestResult get(UUID userId, String role, String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, token(userId, role)).exchange();
	}

	private MvcTestResult lift(UUID userId, String role, UUID customerId, String body) {
		return mvc.post().uri(CUSTOMERS + customerId + "/reservation-suspensions/lift")
			.header(HttpHeaders.AUTHORIZATION, token(userId, role))
			.contentType(MediaType.APPLICATION_JSON).content(body).exchange();
	}

	private MvcTestResult lift(UUID customerId) {
		return lift(admin, "admin", customerId, "{\"note\": \"  Hablé con el dueño.  \"}");
	}

	private JsonNode read(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private void assertProblem(MvcTestResult result, HttpStatus status, String code) {
		assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
	}

	private List<Map<String, Object>> notices(UUID userId, String type) {
		return jdbc.queryForList("""
				select n.body, n.link_path from notifications.notification n
				join notifications.notification_type t using (notification_type_id)
				where n.recipient_app_user_id = ? and t.code = ?""", userId, type);
	}

	// ------------------------------------------------------------------ cuándo se suspende

	/** CA1: 2 en una sucursal y 1 en otra suspenden todo el negocio. */
	@Test
	void theThirdFalseOrderSuspendsEveryBranch() {
		falseOrder(north);
		falseOrder(north);
		assertThat(active()).isZero();
		assertThat(canReserve()).isTrue();

		falseOrder(south);

		assertThat(active()).isEqualTo(1);
		assertThat(canReserve()).isFalse();
		assertThat(accounts.branches(owner)).extracting(CustomerAccounts.Branch::block)
			.allSatisfy(block -> assertThat(block).contains(CustomerAccounts.Block.SUSPENDED));
		for (UUID customerId : List.of(north, south)) {
			assertThat(read(get(advisor, "sales_advisor", CUSTOMERS + customerId)).get("reservationsSuspended").asBoolean())
				.isTrue();
		}
		JsonNode mine = read(get(owner, "customer", MINE));
		assertThat(mine.get("branches").valueStream().map(b -> b.get("canReserve").asBoolean())).containsOnly(false);
		assertThat(mine.toString()).doesNotContainIgnoringCase("falsa").doesNotContain("No contesta");
	}

	@Test
	void aNewBranchOfASuspendedBusinessIsAlsoSuspended() {
		suspend();

		branch(registration, "Calle 9 # 9-9", northAgency);

		assertThat(accounts.branches(owner)).hasSize(3);
		assertThat(canReserve()).isFalse();
	}

	@Test
	void onlyTheLastNinetyDaysCount() {
		Instant today = clock.instant();
		clock.set(today.minus(Duration.ofDays(91)));
		falseOrder(north);
		clock.set(today.minus(Duration.ofDays(89)));
		falseOrder(north);
		clock.set(today);
		falseOrder(north);
		assertThat(active()).as("la de hace 91 días no cuenta").isZero();

		falseOrder(north);

		assertThat(active()).as("la de hace 89 sí").isEqualTo(1);
	}

	@Test
	void otherBusinessesAndRejectedDeliveriesDoNotCount() {
		UUID stranger = branch(registration(user("customer", "Ana")), "Calle 8 # 8-8", northAgency);
		falseOrder(north);
		falseOrder(south);
		falseOrder(stranger);
		jdbc.update("""
				insert into customers.customer_incident (customer_id, incident_type, source_module, source_id, source_event_id)
				values (?, 'delivery_rejection', 'quotes', uuidv7(), uuidv7())""", north);

		assertThat(active()).isZero();
		assertThat(canReserve()).isTrue();
	}

	/** Un cliente del ERP sin cuenta, o con el registro retirado, cuenta solo. */
	@Test
	void aCustomerWithoutAnApprovedBusinessCountsAlone() {
		jdbc.update("update customers.business_registration set status = 'revoked' where business_registration_id = ?",
				registration);
		falseOrder(north);
		falseOrder(north);
		falseOrder(south);
		assertThat(active()).isZero();

		falseOrder(north);

		assertThat(active()).isEqualTo(1);
		assertThat(read(get(admin, "admin", CUSTOMERS + north)).get("reservationsSuspended").asBoolean()).isTrue();
		assertThat(read(get(admin, "admin", CUSTOMERS + south)).get("reservationsSuspended").asBoolean()).isFalse();
	}

	@Test
	void theSameEventTwiceCountsOnce() {
		UUID event = UUID.randomUUID();
		falseOrder(north);
		incidents.addFalseOrder(north, "quotes", UUID.randomUUID(), event, null, advisor);
		incidents.addFalseOrder(north, "quotes", UUID.randomUUID(), event, null, advisor);

		assertThat(active()).isZero();
	}

	@Test
	void twoAtTheSameTimeInDifferentBranchesSuspendOnce() {
		falseOrder(north);
		falseOrder(south);
		List<CompletableFuture<Void>> both = new ArrayList<>();
		for (UUID customerId : List.of(north, south)) {
			both.add(CompletableFuture.runAsync(() -> incidents.addFalseOrder(customerId, "quotes", UUID.randomUUID(),
					UUID.randomUUID(), null, advisor)));
		}
		CompletableFuture.allOf(both.toArray(CompletableFuture[]::new)).join();

		assertThat(active()).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from customers.customer_incident where customer_id in (?, ?)",
				Integer.class, north, south)).isEqualTo(4);
	}

	// ------------------------------------------------------------------ avisos

	/** CA1: a los administradores de las agencias del negocio y a los que no tienen agencia, una sola vez. */
	@Test
	void theAdministratorsOfItsAgenciesHearOnce() {
		UUID southAdmin = staff("admin", "Julia", southAgency);
		UUID headquarters = user("admin", "Rosa");
		UUID otherAdmin = staff("admin", "Nora", agency());

		suspend();
		falseOrder(north);

		String body = "Suspendimos las reservas de Tienda de Ejemplo: " + REASON + ". Revisa el caso.";
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			for (UUID recipient : List.of(admin, southAdmin, headquarters)) {
				assertThat(notices(recipient, "customer_reservations_suspended"))
					.filteredOn(notice -> notice.get("link_path").equals("/panel/clientes/" + south))
					.singleElement()
					.satisfies(notice -> assertThat(notice).containsEntry("body", body));
			}
		});
		assertThat(notices(otherAdmin, "customer_reservations_suspended")).isEmpty();
		assertThat(notices(advisor, "customer_reservations_suspended")).isEmpty();
		// Al cliente no se le avisa: lo ve al intentar pedir
		assertThat(jdbc.queryForObject("select count(*) from notifications.notification where recipient_app_user_id = ?",
				Integer.class, owner)).isZero();
		assertThat(active()).isEqualTo(1);
	}

	@Test
	void suspendingIsAuditedAsThePlatform() {
		suspend();

		Map<String, Object> audit = jdbc.queryForMap("""
				select a.app_user_id, a.new_values ->> 'reason' as reason from security.audit_log a
				join customers.customer_reservation_suspension s
				  on a.entity_id = s.customer_reservation_suspension_id::text
				where a.action = 'customer_reservations.suspend' and s.customer_id = ?""", south);
		assertThat(audit.get("app_user_id")).isNull();
		assertThat(audit).containsEntry("reason", REASON);
	}

	// ------------------------------------------------------------------ los casos

	@Test
	void theStaffSeesTheIncidentsOfTheWholeBusiness() {
		UUID first = falseOrder(north);
		UUID second = falseOrder(south);

		for (String role : List.of("sales_advisor", "admin")) {
			JsonNode page = read(get(role.equals("admin") ? admin : advisor, role, CUSTOMERS + north + "/incidents"));
			assertThat(page.get("nextCursor").isNull()).isTrue();
			assertThat(page.get("items").valueStream().map(i -> i.get("sourceId").asString()))
				.containsExactly(second.toString(), first.toString());
			JsonNode newest = page.get("items").get(0);
			assertThat(newest.get("incidentType").asString()).isEqualTo("false_order");
			assertThat(newest.get("customerId").asString()).isEqualTo(south.toString());
			assertThat(newest.get("address").asString()).isEqualTo("Carrera 5 # 6-7");
			assertThat(newest.get("reason").asString()).isEqualTo("No contesta");
			assertThat(newest.get("createdByName").asString()).isEqualTo("Laura Ficticia");
		}
		// Quien ya no trabaja en la empresa sigue saliendo con su nombre
		jdbc.update("""
				update security.app_user set user_status_id =
				  (select user_status_id from security.user_status where code = 'inactive') where app_user_id = ?""", advisor);
		assertThat(read(get(admin, "admin", CUSTOMERS + north + "/incidents")).get("items").get(0).get("createdByName")
			.asString()).isEqualTo("Laura Ficticia");
	}

	@Test
	void theIncidentsComeInPages() {
		List<String> sent = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			sent.addFirst(falseOrder(i % 2 == 0 ? north : south).toString());
		}
		String uri = CUSTOMERS + south + "/incidents?limit=2";
		List<String> seen = new ArrayList<>();
		String after = "";
		for (int pages = 0; pages < 3; pages++) {
			JsonNode page = read(get(advisor, "sales_advisor", uri + after));
			page.get("items").valueStream().forEach(i -> seen.add(i.get("sourceId").asString()));
			after = page.get("nextCursor").isNull() ? null : "&after=" + page.get("nextCursor").asString();
		}
		assertThat(seen).isEqualTo(sent);
		assertThat(after).isNull();

		assertProblem(get(advisor, "sales_advisor", uri + "&after=otro"), HttpStatus.BAD_REQUEST, "invalid_cursor");
		assertProblem(get(advisor, "sales_advisor", CUSTOMERS + south + "/incidents?limit=0"), HttpStatus.BAD_REQUEST,
				"invalid_paging");
	}

	// ------------------------------------------------------------------ levantarla

	/** CA3 y CA5: desde cualquier sucursal; queda en la auditoría y las anteriores ya no cuentan. */
	@Test
	void theAdministratorLiftsItAndTheCountStartsAgain() {
		suspend();

		// Llegó al límite en la otra sucursal
		assertThat(lift(north)).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(active()).isZero();
		assertThat(canReserve()).isTrue();
		assertThat(jdbc.queryForObject("""
				select count(*) from security.audit_log
				where action = 'customer_reservations.lift' and app_user_id = ?
				  and new_values ->> 'note' = 'Hablé con el dueño.'""", Integer.class, admin)).isEqualTo(1);
		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(notices(owner, "customer_reservations_restored")).singleElement()
				.satisfies(notice -> assertThat(notice)
					.containsEntry("body", "Ya puedes volver a apartar cajas y pedir cotizaciones.")
					.containsEntry("link_path", "/catalogo")));

		clock.advance(Duration.ofMinutes(1));
		falseOrder(north);
		falseOrder(south);
		assertThat(active()).as("van 2 desde que la levantaron").isZero();
		falseOrder(south);
		assertThat(active()).isEqualTo(1);

		// El historial, con la activa primero
		JsonNode history = read(get(admin, "admin", CUSTOMERS + north + "/reservation-suspensions")).get("items");
		assertThat(history.size()).isEqualTo(2);
		assertThat(history.get(0).get("liftedAt").isNull()).isTrue();
		assertThat(history.get(0).get("reason").asString()).isEqualTo(REASON);
		assertThat(history.get(0).get("suspendedBySystem").asBoolean()).isTrue();
		assertThat(history.get(1).get("liftedByName").asString()).isEqualTo("Marta Ficticia");
		assertThat(history.get(1).get("liftNote").asString()).isEqualTo("Hablé con el dueño.");
		// Las incidencias no se borran
		assertThat(read(get(admin, "admin", CUSTOMERS + north + "/incidents")).get("items").size()).isEqualTo(6);
	}

	@Test
	void itIsLiftedOnlyOnce() {
		assertProblem(lift(north), HttpStatus.CONFLICT, "reservations_not_suspended");
		suspend();
		assertThat(lift(south)).hasStatus(HttpStatus.NO_CONTENT);

		assertProblem(lift(north), HttpStatus.CONFLICT, "reservations_not_suspended");
	}

	/** CA4. */
	@Test
	void onlyTheAdministratorLiftsItAndAlwaysWithANote() {
		suspend();
		String note = "{\"note\": \"Hablé con el dueño\"}";
		assertThat(lift(advisor, "sales_advisor", north, note)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(lift(user("billing", "Iris"), "billing", north, note)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(lift(owner, "customer", north, note)).hasStatus(HttpStatus.FORBIDDEN);
		for (String body : List.of("{}", "{\"note\": \"   \"}", "{\"note\": \"" + "x".repeat(251) + "\"}")) {
			assertProblem(lift(admin, "admin", north, body), HttpStatus.BAD_REQUEST, "validation_failed");
		}
		assertThat(active()).isEqualTo(1);

		assertThat(get(advisor, "sales_advisor", CUSTOMERS + north + "/reservation-suspensions"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(owner, "customer", CUSTOMERS + north + "/incidents")).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void anUnknownCustomerIsNotFound() {
		UUID unknown = UUID.randomUUID();
		assertProblem(lift(unknown), HttpStatus.NOT_FOUND, "customer_not_found");
		assertProblem(get(admin, "admin", CUSTOMERS + unknown + "/incidents"), HttpStatus.NOT_FOUND, "customer_not_found");
		assertProblem(get(admin, "admin", CUSTOMERS + unknown + "/reservation-suspensions"), HttpStatus.NOT_FOUND,
				"customer_not_found");
	}

}
