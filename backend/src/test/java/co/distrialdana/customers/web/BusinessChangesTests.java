package co.distrialdana.customers.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import co.distrialdana.customers.BusinessChangeApproved;
import co.distrialdana.customers.BusinessChangeRejected;
import co.distrialdana.customers.BusinessChangeSentToCredit;
import co.distrialdana.customers.BusinessChangeSubmitted;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-CUS-005 CA3, CA4, CA6 y CA7: el cliente pide un cambio de su negocio aprobado, sigue comprando con los datos
 * anteriores, y el personal lo aprueba o lo rechaza. Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@RecordApplicationEvents
class BusinessChangesTests {

	private static final String MINE = "/api/v1/customers/me/business-registration";

	private static final String CHANGES = "/api/v1/customers/business-changes";

	private static final String SYNC = "{\"syncErp\": true}";

	private static final String ONLY_HERE = "{\"syncErp\": false}";

	private static final String RENAME = """
			{"changeType": "main_info",
			 "mainInfo": {"legalName": "Comercializadora Nueva", "businessName": "Tienda Nueva"}}""";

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

	/** Dos municipios que nadie más atiende, cada uno con su agencia. */
	private int town;

	private int agency;

	private int otherTown;

	private int otherAgency;

	private UUID owner;

	private String ownerToken;

	private UUID advisor;

	private String advisorToken;

	private String billingToken;

	private String taxId;

	private UUID registration;

	private UUID first;

	private UUID second;

	private long firstBranch;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		town = freeTown();
		agency = agency(town);
		otherTown = freeTown();
		otherAgency = agency(otherTown);
		owner = user(UserType.CUSTOMER);
		ownerToken = token(owner, "customer");
		advisor = user(UserType.INTERNAL);
		advisorToken = token(advisor, "sales_advisor");
		billingToken = token(user(UserType.INTERNAL), "billing");
		taxId = taxId();
		registration = registration(owner, taxId);
		first = customer(taxId, "Calle 1 # 2-3");
		second = customer(taxId, "Carrera 5 # 6-7");
		firstBranch = branch(registration, "Calle 1 # 2-3", first);
		branch(registration, "Carrera 5 # 6-7", second);
	}

	// ----- Datos de prueba -----

	private int freeTown() {
		return jdbc.queryForObject("""
				select municipality_id from locations.municipality m
				where not exists (select 1 from locations.agency_coverage c where c.municipality_id = m.municipality_id)
				order by random() limit 1""", Integer.class);
	}

	private int agency(int municipality) {
		int id = jdbc.queryForObject(
				"insert into locations.agency (name, municipality_id) values (?, ?) returning agency_id", Integer.class,
				"Agencia Ficticia " + UUID.randomUUID(), municipality);
		jdbc.update("insert into locations.agency_coverage (agency_id, municipality_id) values (?, ?)", id, municipality);
		return id;
	}

	private UUID user(UserType type) {
		return tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), type,
				"cambios-" + UUID.randomUUID() + "@example.com")).getId());
	}

	private String token(UUID userId, String... roles) {
		return "Bearer " + testSessions.issue(userId, List.of(roles), clock.instant());
	}

	private static String taxId() {
		return "9" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L) + "-1";
	}

	private UUID registration(UUID userId, String document) {
		return jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name, business_name,
				  phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', ?, 'Comercializadora de Ejemplo', 'Tienda de Ejemplo', '3000000000',
				  'tienda@example.com', 'approved', ?, now()) returning business_registration_id""", UUID.class, userId,
				document, userId);
	}

	private UUID customer(String document, String address) {
		return jdbc.queryForObject("""
				insert into customers.customer (erp_code, business_name, tax_id, phone, email, agency_id, municipality_id,
				  zone, address, latitude, longitude)
				values (?, 'NOMBRE SOLO DEL ERP', ?, '3000000000', 'tienda@example.com', ?, ?, 'Centro', ?, 2.9273,
				  -75.2819) returning customer_id""", UUID.class, "T-" + UUID.randomUUID().toString().substring(0, 8),
				document, agency, town, address);
	}

	private long branch(UUID registrationId, String address, UUID customerId) {
		return jdbc.queryForObject("""
				insert into customers.business_registration_branch (business_registration_id, address, neighborhood,
				  municipality_id, latitude, longitude, customer_id)
				values (?, ?, 'Centro', ?, 2.9273, -75.2819, ?) returning business_registration_branch_id""", Long.class,
				registrationId, address, town, customerId);
	}

	private String branchJson(String address, String neighborhood, int municipality) {
		return """
				{"address": "%s", "neighborhood": %s, "municipalityId": %d, "latitude": 2.9273, "longitude": -75.2819}"""
			.formatted(address, neighborhood == null ? "null" : "\"" + neighborhood + "\"", municipality);
	}

	private String move(String address) {
		return update(firstBranch, branchJson(address, "Centro", town));
	}

	private static String update(long branchId, String branch) {
		return "{\"changeType\": \"branch_update\", \"branchId\": " + branchId + ", \"branch\": " + branch + "}";
	}

	private static String open(String branch) {
		return "{\"changeType\": \"new_branch\", \"branch\": " + branch + "}";
	}

	// ----- Peticiones -----

	private MvcTestResult request(String token, String body) {
		return mvc.post()
			.uri(MINE + "/changes")
			.header(HttpHeaders.AUTHORIZATION, token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	/** Pide el cambio y devuelve su identificador. */
	private String requested(String body) {
		MvcTestResult result = request(ownerToken, body);
		assertThat(result).hasStatus(HttpStatus.CREATED);
		return json.readTree(result.getResponse().getContentAsByteArray()).get("changeId").asString();
	}

	private MvcTestResult cancel(String token, String changeId) {
		return mvc.post().uri(MINE + "/changes/" + changeId + "/cancel").header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private MvcTestResult get(String token, String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private JsonNode read(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private JsonNode mine() {
		return read(get(ownerToken, MINE));
	}

	private JsonNode review(String changeId) {
		return read(get(advisorToken, CHANGES + "/" + changeId));
	}

	private String etag(String changeId) {
		return get(advisorToken, CHANGES + "/" + changeId).getResponse().getHeader(HttpHeaders.ETAG);
	}

	private MvcTestResult act(String token, String changeId, String action, String ifMatch, String body) {
		var request = mvc.post().uri(CHANGES + "/" + changeId + "/" + action).header(HttpHeaders.AUTHORIZATION, token);
		if (ifMatch != null) {
			request = request.header(HttpHeaders.IF_MATCH, ifMatch);
		}
		if (body != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return request.exchange();
	}

	private MvcTestResult approve(String token, String changeId, String body) {
		return act(token, changeId, "approve", etag(changeId), body);
	}

	private static void assertCode(MvcTestResult result, HttpStatus status, String code) {
		assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
	}

	private Map<String, Object> customerRow(UUID customerId) {
		return jdbc.queryForMap("select * from customers.customer where customer_id = ?", customerId);
	}

	private List<String> erpLines(UUID customerId) {
		return jdbc.queryForList("""
				select string_agg((c ->> 'field') || ': ' || coalesce(c ->> 'erpValue', '—') || ' → '
				                  || coalesce(c ->> 'newValue', '—'), ', ' order by c ->> 'field')
				from customers.erp_change e cross join lateral jsonb_array_elements(e.changes) c
				where e.customer_id = ? group by e.erp_change_id order by e.erp_change_id""", String.class, customerId);
	}

	private int audits(String action, String changeId) {
		return jdbc.queryForObject("""
				select count(*) from security.audit_log
				where module = 'customers' and action = ? and entity_id = ?""", Integer.class,
				"business_change." + action, changeId);
	}

	private String status(String changeId) {
		return jdbc.queryForObject("""
				select status::text from customers.business_change_request
				where business_change_request_id = ?::uuid""", String.class, changeId);
	}

	// ----- El cliente -----

	@Test
	void aBranchChangeTouchesNothingUntilItIsApproved() {
		MvcTestResult result = request(ownerToken, move("Calle 4 # 5-6"));
		assertThat(result).hasStatus(HttpStatus.CREATED);
		JsonNode change = json.readTree(result.getResponse().getContentAsByteArray());
		assertThat(change.get("status").asString()).isEqualTo("in_review");
		assertThat(change.get("branchId").asLong()).isEqualTo(firstBranch);
		assertThat(change.get("branch").get("address").asString()).isEqualTo("Calle 4 # 5-6");

		JsonNode mine = mine();
		assertThat(mine.get("status").asString()).isEqualTo("approved");
		assertThat(mine.get("branches").get(0).get("address").asString()).isEqualTo("Calle 1 # 2-3");
		assertThat(mine.get("branches").get(0).get("canReserve").asBoolean()).isTrue();
		assertThat(mine.get("changes").get(0).get("changeId").asString()).isEqualTo(change.get("changeId").asString());
		assertThat(customerRow(first)).containsEntry("address", "Calle 1 # 2-3");
		assertThat(erpLines(first)).isEmpty();
		assertThat(events.stream(BusinessChangeSubmitted.class)
			.filter(event -> event.registrationId().equals(registration))).singleElement()
			.satisfies(event -> assertThat(event.municipalityIds()).containsExactly(town));
	}

	@Test
	void eachSectionHasOnlyOneOpenChange() {
		requested(RENAME);
		requested(move("Calle 4 # 5-6"));
		assertCode(request(ownerToken, RENAME), HttpStatus.CONFLICT, "change_already_open");
		assertCode(request(ownerToken, move("Calle 7 # 8-9")), HttpStatus.CONFLICT, "change_already_open");
		// Sucursales nuevas puede haber varias
		requested(open(branchJson("Calle 10 # 1-1", null, town)));
		requested(open(branchJson("Calle 11 # 1-1", null, town)));
		assertThat(mine().get("changes")).hasSize(4);
	}

	@Test
	void twoRequestsAtTheSameTimeLeaveOnlyOneOpen() throws Exception {
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			List<Callable<MvcTestResult>> calls = List.of(() -> request(ownerToken, move("Calle 4 # 5-6")),
					() -> request(ownerToken, move("Calle 7 # 8-9")));
			List<Integer> answers = new java.util.ArrayList<>();
			for (Future<MvcTestResult> call : pool.invokeAll(calls)) {
				answers.add(call.get().getResponse().getStatus());
			}
			assertThat(answers).containsExactlyInAnyOrder(201, 409);
		}
		assertThat(mine().get("changes")).hasSize(1);
	}

	@Test
	void theCustomerCancelsTheRequest() {
		String changeId = requested(RENAME);
		assertThat(cancel(ownerToken, changeId)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mine().get("changes")).isEmpty();
		assertCode(cancel(ownerToken, changeId), HttpStatus.CONFLICT, "change_not_open");
		// Ya puede pedir otro
		requested(RENAME);
	}

	@Test
	void anotherAccountSeesAndTouchesNothing() {
		String changeId = requested(move("Calle 4 # 5-6"));
		UUID other = user(UserType.CUSTOMER);
		String otherToken = token(other, "customer");
		assertCode(request(otherToken, RENAME), HttpStatus.NOT_FOUND, "registration_not_found");
		registration(other, taxId());
		assertCode(request(otherToken, move("Calle 9 # 9-9")), HttpStatus.NOT_FOUND, "branch_not_found");
		assertCode(cancel(otherToken, changeId), HttpStatus.NOT_FOUND, "change_not_found");
		assertThat(read(get(otherToken, MINE)).get("changes")).isEmpty();
		assertThat(get(ownerToken, CHANGES + "/" + changeId)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(ownerToken, CHANGES)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(status(changeId)).isEqualTo("pending");
	}

	@Test
	void whatCannotBeRequested() {
		assertCode(request(ownerToken, move("Calle 1 # 2-3")), HttpStatus.UNPROCESSABLE_CONTENT, "nothing_to_change");
		assertCode(request(ownerToken, """
				{"changeType": "main_info", "mainInfo": {"legalName": "Comercializadora de Ejemplo",
				 "businessName": " Tienda de Ejemplo "}}"""), HttpStatus.UNPROCESSABLE_CONTENT, "nothing_to_change");
		assertCode(request(ownerToken, open(branchJson("Calle 4 # 5-6", null, 32_000))),
				HttpStatus.UNPROCESSABLE_CONTENT, "unknown_municipality");
		// Cada tipo trae lo suyo
		for (String body : List.of("{}", "{\"changeType\": \"main_info\"}", "{\"changeType\": \"otro\"}",
				"{\"changeType\": \"new_branch\"}",
				"{\"changeType\": \"branch_update\", \"branch\": " + branchJson("Calle 4", null, town) + "}")) {
			assertThat(request(ownerToken, body)).hasStatus(HttpStatus.BAD_REQUEST);
		}
		jdbc.update("""
				update customers.business_registration_branch
				set disabled_at = now(), disabled_by = ?, disabled_reason = 'Cerró' where business_registration_branch_id = ?""",
				advisor, firstBranch);
		assertCode(request(ownerToken, move("Calle 4 # 5-6")), HttpStatus.CONFLICT, "branch_disabled");
		jdbc.update("update customers.business_registration set status = 'pending' where business_registration_id = ?",
				registration);
		assertCode(request(ownerToken, RENAME), HttpStatus.CONFLICT, "registration_not_approved");
	}

	// ----- El personal -----

	@Test
	void theReviewerSeesTodayAndTheRequest() {
		String older = requested(update(firstBranch, branchJson("Calle 4 # 5-6", "Norte", otherTown)));
		clock.advance(java.time.Duration.ofSeconds(5));
		String newer = requested(RENAME);

		JsonNode items = read(get(advisorToken, CHANGES + "?agencyId=" + agency)).get("items");
		assertThat(items.valueStream().map(item -> item.get("changeId").asString())).containsExactly(older, newer);
		assertThat(items.get(0).get("agencyIds").valueStream().map(JsonNode::asInt)).containsExactly(agency);
		assertThat(read(get(advisorToken, CHANGES + "?agencyId=" + otherAgency)).get("items")).isEmpty();
		assertThat(read(get(advisorToken, CHANGES + "?status=approved&agencyId=" + agency)).get("items")).isEmpty();
		assertThat(get(advisorToken, CHANGES + "?status=otro")).hasStatus(HttpStatus.BAD_REQUEST);

		JsonNode branch = review(older);
		assertThat(branch.get("customerId").asString()).isEqualTo(first.toString());
		assertThat(branch.get("currentBranch").get("address").asString()).isEqualTo("Calle 1 # 2-3");
		assertThat(branch.get("branch").get("address").asString()).isEqualTo("Calle 4 # 5-6");
		assertThat(branch.get("changedFields").valueStream().map(JsonNode::asString))
			.containsExactly("address", "neighborhood", "municipalityId");
		// El municipio nuevo es de otra agencia: va al ERP sí o sí
		assertThat(branch.get("erpSyncRequired").asBoolean()).isTrue();
		assertThat(branch.get("agencyChanges").asBoolean()).isTrue();

		JsonNode main = review(newer);
		assertThat(main.get("currentMainInfo").get("businessName").asString()).isEqualTo("Tienda de Ejemplo");
		assertThat(main.get("mainInfo").get("businessName").asString()).isEqualTo("Tienda Nueva");
		assertThat(main.get("changedFields").valueStream().map(JsonNode::asString))
			.containsExactly("legalName", "businessName");
		assertThat(main.get("erpSyncRequired").asBoolean()).isFalse();
		assertCode(get(advisorToken, CHANGES + "/" + UUID.randomUUID()), HttpStatus.NOT_FOUND, "change_not_found");
	}

	@Test
	void approvingABranchChangeAppliesItAndSendsItToTheErp() {
		String changeId = requested(update(firstBranch, branchJson("Calle 4 # 5-6", "Norte", town)));
		assertThat(act(advisorToken, changeId, "approve", null, SYNC)).hasStatus(HttpStatus.PRECONDITION_REQUIRED);
		assertThat(act(advisorToken, changeId, "approve", "\"9\"", SYNC)).hasStatus(HttpStatus.PRECONDITION_FAILED);
		assertThat(act(billingToken, changeId, "approve", etag(changeId), SYNC)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(approve(advisorToken, changeId, "{}")).hasStatus(HttpStatus.BAD_REQUEST);

		assertThat(approve(advisorToken, changeId, SYNC)).hasStatus(HttpStatus.NO_CONTENT);

		JsonNode mine = mine();
		assertThat(mine.get("changes")).isEmpty();
		assertThat(mine.get("branches").get(0).get("address").asString()).isEqualTo("Calle 4 # 5-6");
		assertThat(mine.get("branches").get(0).get("neighborhood").asString()).isEqualTo("Norte");
		assertThat(customerRow(first)).containsEntry("address", "Calle 4 # 5-6").containsEntry("zone", "Norte")
			.containsEntry("business_name", "NOMBRE SOLO DEL ERP");
		assertThat(customerRow(second)).containsEntry("address", "Carrera 5 # 6-7");
		assertThat(erpLines(first))
			.containsExactly("address: Calle 1 # 2-3 → Calle 4 # 5-6, neighborhood: Centro → Norte");
		assertThat(erpLines(second)).isEmpty();
		assertThat(audits("approve", changeId)).isEqualTo(1);
		assertThat(events.stream(BusinessChangeApproved.class)
			.filter(event -> event.changeId().toString().equals(changeId))).hasSize(1);
		assertCode(approve(advisorToken, changeId, SYNC), HttpStatus.CONFLICT, "change_not_open");
	}

	@Test
	void withoutTheErpTheChangeStaysHereAndALaterOneSendsEverything() {
		String changeId = requested(move("Calle 4 # 5-6"));
		assertThat(approve(advisorToken, changeId, ONLY_HERE)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(customerRow(first)).containsEntry("address", "Calle 4 # 5-6");
		assertThat(erpLines(first)).isEmpty();
		assertThat(declined()).isTrue();

		// El siguiente sí va: el ERP nunca supo de la dirección, así que la sucursal va completa y sin valor anterior
		String next = requested(update(firstBranch, branchJson("Calle 4 # 5-6", "Norte", town)));
		assertThat(approve(advisorToken, next, SYNC)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(erpLines(first)).containsExactly(
				"address: — → Calle 4 # 5-6, latitude: — → 2.9273, longitude: — → -75.2819, neighborhood: — → Norte");
		assertThat(declined()).isFalse();
	}

	private Boolean declined() {
		return jdbc.queryForObject("""
				select erp_sync_declined from customers.business_registration_branch
				where business_registration_branch_id = ?""", Boolean.class, firstBranch);
	}

	@Test
	void anotherMunicipalityAlwaysGoesToTheErp() {
		String changeId = requested(update(firstBranch, branchJson("Calle 1 # 2-3", "Centro", otherTown)));
		assertCode(approve(advisorToken, changeId, ONLY_HERE), HttpStatus.UNPROCESSABLE_CONTENT, "erp_sync_required");
		assertThat(approve(advisorToken, changeId, SYNC)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mine().get("branches").get(0).get("municipalityId").asInt()).isEqualTo(otherTown);
		// El municipio y la agencia del cliente los cambia el ERP con su importación
		assertThat(customerRow(first)).containsEntry("municipality_id", town).containsEntry("agency_id", agency);
		assertThat(erpLines(first)).containsExactly("municipalityId: " + town + " → " + otherTown);

		// De vuelta, antes de cargarlo: la línea parte de lo que dejó la anterior
		String back = requested(update(firstBranch, branchJson("Calle 1 # 2-3", "Centro", town)));
		assertThat(approve(advisorToken, back, SYNC)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(erpLines(first)).last().isEqualTo("municipalityId: " + otherTown + " → " + town);
	}

	@Test
	void theNewNameGoesToTheRegistrationAndToEveryCustomerInTheErpList() {
		String changeId = requested(RENAME);
		assertThat(approve(advisorToken, changeId, SYNC)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mine().get("businessName").asString()).isEqualTo("Tienda Nueva");
		assertThat(mine().get("legalName").asString()).isEqualTo("Comercializadora Nueva");
		for (UUID customerId : List.of(first, second)) {
			assertThat(customerRow(customerId)).containsEntry("business_name", "NOMBRE SOLO DEL ERP");
			assertThat(erpLines(customerId)).containsExactly(
					"businessName: NOMBRE SOLO DEL ERP → Tienda Nueva, legalName: — → Comercializadora Nueva");
		}

		String again = requested("""
				{"changeType": "main_info", "mainInfo": {"legalName": "Comercializadora Nueva", "businessName": "Tienda Dos"}}""");
		assertThat(approve(advisorToken, again, ONLY_HERE)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mine().get("businessName").asString()).isEqualTo("Tienda Dos");
		assertThat(erpLines(first)).hasSize(1);
	}

	@Test
	void aRejectedChangeShowsTheReasonUntilTheNextOne() {
		String changeId = requested(move("Calle 4 # 5-6"));
		assertThat(act(advisorToken, changeId, "reject", etag(changeId), "{\"note\": \" \"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(act(advisorToken, changeId, "reject", etag(changeId), "{\"note\": \"Esa dirección no existe\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		JsonNode rejected = mine().get("changes").get(0);
		assertThat(rejected.get("status").asString()).isEqualTo("rejected");
		assertThat(rejected.get("reviewNote").asString()).isEqualTo("Esa dirección no existe");
		assertThat(mine().get("branches").get(0).get("address").asString()).isEqualTo("Calle 1 # 2-3");
		assertThat(events.stream(BusinessChangeRejected.class)
			.filter(event -> event.changeId().toString().equals(changeId))).hasSize(1);
		assertThat(audits("reject", changeId)).isEqualTo(1);

		clock.advance(java.time.Duration.ofSeconds(5));
		requested(move("Calle 7 # 8-9"));
		assertThat(mine().get("changes").valueStream().map(change -> change.get("status").asString()))
			.containsExactly("in_review");
	}

	@Test
	void aNewBranchIsLinkedToItsErpCustomer() {
		UUID third = customer(taxId, "Calle 10 # 1-1");
		UUID taken = customer(taxId, "Calle 99 # 1-1");
		branch(registration(user(UserType.CUSTOMER), taxId()), "Calle 99 # 1-1", taken);
		String changeId = requested(open(branchJson("Calle 10 # 1-1", "Centro", town)));
		assertThat(mine().get("branches")).hasSize(2);

		// Solo los clientes del ERP que nadie tiene, con la coincidencia ya escogida
		JsonNode review = review(changeId);
		assertThat(review.get("erpCustomers").valueStream().map(item -> item.get("customerId").asString()))
			.containsExactly(third.toString());
		assertThat(review.get("suggestedCustomerId").asString()).isEqualTo(third.toString());
		assertThat(review.get("changedFields")).isEmpty();

		assertCode(approve(advisorToken, changeId, SYNC), HttpStatus.UNPROCESSABLE_CONTENT, "invalid_branch_link");
		assertCode(approve(advisorToken, changeId, link(UUID.randomUUID())), HttpStatus.UNPROCESSABLE_CONTENT,
				"unknown_customer");
		assertCode(approve(advisorToken, changeId, link(taken)), HttpStatus.CONFLICT, "customer_has_account");
		assertCode(approve(advisorToken, changeId, link(first)), HttpStatus.UNPROCESSABLE_CONTENT, "duplicate_customer");
		assertCode(approve(advisorToken, changeId, "{\"erpCode\": \"N-1\"}"), HttpStatus.UNPROCESSABLE_CONTENT,
				"erp_code_not_allowed");

		assertThat(approve(advisorToken, changeId, link(third))).hasStatus(HttpStatus.NO_CONTENT);
		JsonNode added = mine().get("branches").get(2);
		assertThat(added.get("customerId").asString()).isEqualTo(third.toString());
		assertThat(added.get("canReserve").asBoolean()).isTrue();
		assertThat(mine().get("changes")).isEmpty();
	}

	private static String link(UUID customerId) {
		return "{\"customerId\": \"" + customerId + "\"}";
	}

	@Test
	void creditCreatesTheBranchThatIsNotInTheErp() {
		String rename = requested(RENAME);
		assertCode(act(advisorToken, rename, "send-to-credit", etag(rename), null), HttpStatus.UNPROCESSABLE_CONTENT,
				"not_a_new_branch");
		String changeId = requested(open(branchJson("Calle 10 # 1-1", "Norte", otherTown)));
		assertThat(act(billingToken, changeId, "send-to-credit", etag(changeId), null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(act(advisorToken, changeId, "send-to-credit", etag(changeId), null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertCode(act(advisorToken, changeId, "send-to-credit", etag(changeId), null), HttpStatus.CONFLICT,
				"change_not_open");
		assertThat(events.stream(BusinessChangeSentToCredit.class)
			.filter(event -> event.changeId().toString().equals(changeId))).hasSize(1);
		// Al cliente no se le dice que pasó a cartera
		assertThat(mine().get("changes").valueStream().map(change -> change.get("status").asString()))
			.containsExactly("in_review", "in_review");

		// A cartera le salen solo las suyas
		assertThat(read(get(billingToken, CHANGES + "?agencyId=" + otherAgency)).get("items").valueStream()
			.map(item -> item.get("changeId").asString())).containsExactly(changeId);
		assertThat(read(get(billingToken, CHANGES + "?agencyId=" + agency)).get("items")).isEmpty();

		String erpCode = "N-" + UUID.randomUUID().toString().substring(0, 8);
		String body = "{\"erpCode\": \"" + erpCode + "\"}";
		assertThat(act(advisorToken, changeId, "approve", etag(changeId), body)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(approve(billingToken, changeId, body)).hasStatus(HttpStatus.NO_CONTENT);

		UUID created = UUID.fromString(mine().get("branches").get(2).get("customerId").asString());
		assertThat(customerRow(created)).containsEntry("erp_code", erpCode).containsEntry("agency_id", otherAgency)
			.containsEntry("zone", "Norte");
		assertThat(erpLines(created)).singleElement().asString().contains("address: — → Calle 10 # 1-1", "erpCode");
	}

	@Test
	void approvingAndCancellingAtTheSameTimeHasOneWinner() throws Exception {
		String changeId = requested(move("Calle 4 # 5-6"));
		String etag = etag(changeId);
		try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
			List<Callable<MvcTestResult>> calls = List.of(() -> act(advisorToken, changeId, "approve", etag, SYNC),
					() -> cancel(ownerToken, changeId));
			long won = 0;
			for (Future<MvcTestResult> call : pool.invokeAll(calls)) {
				int status = call.get().getResponse().getStatus();
				assertThat(status).isIn(204, 409, 412);
				won += status == 204 ? 1 : 0;
			}
			assertThat(won).isEqualTo(1);
		}
		boolean approved = status(changeId).equals("approved");
		assertThat(customerRow(first)).containsEntry("address", approved ? "Calle 4 # 5-6" : "Calle 1 # 2-3");
	}

	@Test
	void revokingTheRegistrationCancelsItsOpenChanges() {
		String rename = requested(RENAME);
		String newBranch = requested(open(branchJson("Calle 10 # 1-1", null, town)));
		String path = "/api/v1/customers/business-registrations/" + registration;
		assertThat(mvc.post()
			.uri(path + "/reject")
			.header(HttpHeaders.AUTHORIZATION, advisorToken)
			.header(HttpHeaders.IF_MATCH, get(advisorToken, path).getResponse().getHeader(HttpHeaders.ETAG))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"note\": \"El documento estaba mal\"}")
			.exchange()).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(status(rename)).isEqualTo("cancelled");
		assertThat(status(newBranch)).isEqualTo("cancelled");
	}

	@Test
	void disablingABranchCancelsItsOpenChange() {
		String rename = requested(RENAME);
		String changeId = requested(move("Calle 4 # 5-6"));
		assertThat(mvc.post()
			.uri("/api/v1/customers/customers/" + first + "/branch/disable")
			.header(HttpHeaders.AUTHORIZATION, token(user(UserType.INTERNAL), "admin"))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"reason\": \"La tienda cerró\", \"syncErp\": false}")
			.exchange()).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(status(changeId)).isEqualTo("cancelled");
		assertThat(status(rename)).isEqualTo("pending");
	}

}
