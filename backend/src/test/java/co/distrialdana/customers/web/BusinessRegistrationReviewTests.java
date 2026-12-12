package co.distrialdana.customers.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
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
import co.distrialdana.customers.BusinessRegistrationApproved;
import co.distrialdana.customers.BusinessRegistrationRejected;
import co.distrialdana.customers.NewCustomerSentToCredit;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-CUS-002 CA5 a CA7 y CA9: el personal cruza el registro con el ERP por dentro y lo aprueba con un solo botón, lo
 * pasa a cartera o lo rechaza (Q-017). Todos los datos son ficticios. Cada prueba usa su propia agencia y sus propios
 * documentos, para no cruzarse con las demás.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@RecordApplicationEvents
class BusinessRegistrationReviewTests {

	private static final String MINE = "/api/v1/customers/me/business-registration";

	private static final String REVIEW = "/api/v1/customers/business-registrations";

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

	/** Un municipio sin agencia, que esta prueba pone bajo una agencia nueva. */
	private int municipality;

	private int agency;

	private UUID advisor;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		municipality = jdbc.queryForObject("""
				select municipality_id from locations.municipality m
				where not exists (select 1 from locations.agency_coverage c where c.municipality_id = m.municipality_id)
				order by dane_code desc limit 1""", Integer.class);
		agency = jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id) values (?, ?) returning agency_id""",
				Integer.class, "Agencia de prueba " + UUID.randomUUID(), municipality);
		jdbc.update("insert into locations.agency_coverage (agency_id, municipality_id) values (?, ?)", agency,
				municipality);
		advisor = user(UserType.INTERNAL);
	}

	private UUID user(UserType type) {
		return tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), type,
				"revision-" + UUID.randomUUID() + "@example.com")).getId());
	}

	private String token(UUID userId, String... roles) {
		return "Bearer " + testSessions.issue(userId, List.of(roles), clock.instant());
	}

	private String advisorToken() {
		return token(advisor, "sales_advisor");
	}

	private static String taxId() {
		return "9" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L) + "-1";
	}

	/** Un cliente del ERP con datos viejos, en el municipio de la prueba. */
	private UUID erpCustomer(String taxId, String address) {
		return jdbc.queryForObject("""
				insert into customers.customer (erp_code, business_name, tax_id, email, phone, agency_id,
				  municipality_id, address, latitude, longitude)
				values (?, 'Tienda Vieja', ?, 'viejo@example.com', '3110000000', ?, ?, ?, 1.000000, -75.000000)
				returning customer_id""", UUID.class, "C-" + UUID.randomUUID().toString().substring(0, 8), taxId,
				agency, municipality, address);
	}

	/** El cliente registra su negocio con una sucursal y devuelve su token. */
	private String register(String taxId) {
		String customer = token(user(UserType.CUSTOMER), "customer");
		assertThat(mvc.post()
			.uri(MINE)
			.header(HttpHeaders.AUTHORIZATION, customer)
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"documentType": "NIT", "taxId": "%s", "legalName": "Comercializadora de Ejemplo",
					 "businessName": "Tienda de Ejemplo", "phone": "3000000000", "email": "tienda@example.com",
					 "branches": [{"address": "Calle 1 # 2-3", "neighborhood": "Centro", "municipalityId": %d,
					               "latitude": 2.9273, "longitude": -75.2819}]}"""
				.formatted(taxId, municipality))
			.exchange()).hasStatus(HttpStatus.CREATED);
		return customer;
	}

	private JsonNode mine(String customer) {
		return read(mvc.get().uri(MINE).header(HttpHeaders.AUTHORIZATION, customer).exchange());
	}

	private MvcTestResult list(String token, String query) {
		return mvc.get().uri(REVIEW + "?agencyId=" + agency + query).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private MvcTestResult review(String token, String registrationId) {
		return mvc.get().uri(REVIEW + "/" + registrationId).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private MvcTestResult post(String token, String path, String ifMatch, String body) {
		var request = mvc.post().uri(REVIEW + path).header(HttpHeaders.AUTHORIZATION, token);
		if (ifMatch != null) {
			request = request.header(HttpHeaders.IF_MATCH, ifMatch);
		}
		if (body != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return request.exchange();
	}

	private String etag(String registrationId) {
		return review(advisorToken(), registrationId).getResponse().getHeader(HttpHeaders.ETAG);
	}

	private static String link(JsonNode branch, String field, String value) {
		return """
				{"branches": [{"branchId": %d, "%s": "%s"}]}""".formatted(branch.get("branchId").asLong(), field, value);
	}

	private JsonNode read(MvcTestResult result) {
		try {
			return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
		}
		catch (UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Test
	void theQueuePutsQuickReviewsFirstAndThenTheOldest() {
		String taxId = taxId();
		erpCustomer(taxId, "Calle 1 # 2-3");
		String first = register(taxId);
		clock.set(clock.instant().plusSeconds(60));
		String second = register(taxId());
		assertThat(mvc.post().uri(MINE + "/quick-review").header(HttpHeaders.AUTHORIZATION, second).exchange())
			.hasStatus(HttpStatus.NO_CONTENT);

		JsonNode page = read(list(advisorToken(), ""));
		List<String> ids = page.get("items").valueStream().map(item -> item.get("registrationId").asString()).toList();
		assertThat(ids).containsExactly(mine(second).get("registrationId").asString(),
				mine(first).get("registrationId").asString());
		JsonNode quick = page.get("items").get(0);
		assertThat(quick.get("quickReviewRequested").asBoolean()).isTrue();
		assertThat(quick.get("hasErpMatch").asBoolean()).isFalse();
		assertThat(quick.get("agencyIds").get(0).asInt()).isEqualTo(agency);
		assertThat(page.get("items").get(1).get("hasErpMatch").asBoolean()).isTrue();
		assertThat(page.get("page").get("totalElements").asLong()).isEqualTo(2);

		// Cartera ve solo los clientes nuevos; el cliente no ve la lista
		assertThat(read(list(token(user(UserType.INTERNAL), "billing"), "")).get("items")).isEmpty();
		assertThat(list(first, "")).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void theReviewerSeesTheErpMatchWhatChangedAndTheSuggestedCustomer() {
		String taxId = taxId();
		UUID match = erpCustomer(taxId.replace("-", ""), "Carrera 9 # 9-9");
		String customer = register(taxId);
		String registrationId = mine(customer).get("registrationId").asString();

		// CA5: los datos del cliente al lado del ERP, con lo que cambió y la coincidencia ya escogida
		MvcTestResult result = review(advisorToken(), registrationId);
		assertThat(result).hasStatusOk();
		assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).isNotBlank();
		JsonNode review = read(result);
		assertThat(review.get("taxId").asString()).isEqualTo(taxId);
		assertThat(review.get("status").asString()).isEqualTo("pending");
		assertThat(review.get("documentHasApprovedAccount").asBoolean()).isFalse();
		assertThat(review.get("erpCustomers").get(0).get("customerId").asString()).isEqualTo(match.toString());
		JsonNode branch = review.get("branchReviews").get(0);
		assertThat(branch.get("suggestedCustomerId").asString()).isEqualTo(match.toString());
		assertThat(branch.get("changedFields").valueStream().map(JsonNode::asString))
			.containsExactlyInAnyOrder("address", "neighborhood", "phone", "email", "latitude", "longitude");

		assertThat(review(advisorToken(), UUID.randomUUID().toString())).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void approvingLinksEachBranchAndSendsTheChangesToTheErpList() {
		String taxId = taxId();
		UUID match = erpCustomer(taxId, "Carrera 9 # 9-9");
		String customer = register(taxId);
		String registrationId = mine(customer).get("registrationId").asString();
		JsonNode branch = read(review(advisorToken(), registrationId)).get("branchReviews").get(0);
		String body = link(branch, "customerId", match.toString());

		// Sin If-Match o con una versión vieja, no aprueba
		assertThat(post(advisorToken(), "/" + registrationId + "/approve", null, body))
			.hasStatus(HttpStatus.PRECONDITION_REQUIRED);
		assertThat(post(advisorToken(), "/" + registrationId + "/approve", "\"999\"", body))
			.hasStatus(HttpStatus.PRECONDITION_FAILED);

		// CA6: un solo botón
		assertThat(post(advisorToken(), "/" + registrationId + "/approve", etag(registrationId), body))
			.hasStatus(HttpStatus.NO_CONTENT);

		JsonNode approved = mine(customer);
		assertThat(approved.get("status").asString()).isEqualTo("approved");
		assertThat(approved.get("branches").get(0).get("customerId").asString()).isEqualTo(match.toString());
		// CA10: ya puede reservar, en la agencia del ERP
		assertThat(approved.get("branches").get(0).get("canReserve").asBoolean()).isTrue();
		assertThat(approved.get("branches").get(0).get("agencyId").asInt()).isEqualTo(agency);
		// Los datos del registro mandan en contacto y ubicación; el código y la agencia siguen siendo del ERP
		assertThat(jdbc.queryForMap("select address, zone, phone, email, latitude, agency_id from customers.customer"
				+ " where customer_id = ?", match))
			.containsEntry("address", "Calle 1 # 2-3")
			.containsEntry("zone", "Centro")
			.containsEntry("phone", "3000000000")
			.containsEntry("email", "tienda@example.com")
			.containsEntry("latitude", new BigDecimal("2.927300"))
			.containsEntry("agency_id", agency);
		assertThat(jdbc.queryForObject("""
				select count(*) from customers.erp_change
				where customer_id = ? and change_type = 'data_update' and exported_at is null
				  and changes @> '[{"field": "address", "erpValue": "Carrera 9 # 9-9", "newValue": "Calle 1 # 2-3"},
				                  {"field": "neighborhood", "newValue": "Centro"}]'""",
				Integer.class, match)).isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				select count(*) from security.audit_log
				where module = 'customers' and action = 'business_registration.approve' and app_user_id = ?
				  and entity_id = ?""", Integer.class, advisor, registrationId)).isEqualTo(1);
		assertThat(events.stream(BusinessRegistrationApproved.class)
			.filter(event -> event.registrationId().toString().equals(registrationId))).hasSize(1);

		// Ya aprobado, no se aprueba otra vez
		assertThat(post(advisorToken(), "/" + registrationId + "/approve", etag(registrationId), body))
			.hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void aDocumentOrACustomerBelongsToOnlyOneAccount() {
		String taxId = taxId();
		UUID match = erpCustomer(taxId, "Calle 1 # 2-3");
		String owner = register(taxId);
		String ownerId = mine(owner).get("registrationId").asString();
		JsonNode ownerBranch = read(review(advisorToken(), ownerId)).get("branchReviews").get(0);
		assertThat(post(advisorToken(), "/" + ownerId + "/approve", etag(ownerId),
				link(ownerBranch, "customerId", match.toString())))
			.hasStatus(HttpStatus.NO_CONTENT);

		// Otra cuenta con el mismo NIT: el revisor lo ve y no puede aprobarla
		String other = register(taxId);
		String otherId = mine(other).get("registrationId").asString();
		JsonNode review = read(review(advisorToken(), otherId));
		assertThat(review.get("documentHasApprovedAccount").asBoolean()).isTrue();
		assertThat(post(advisorToken(), "/" + otherId + "/approve", etag(otherId),
				link(review.get("branchReviews").get(0), "customerId", match.toString())))
			.hasStatus(HttpStatus.CONFLICT);

		// Ni el cliente del ERP de otra cuenta, aunque el NIT sea otro
		String third = register(taxId());
		String thirdId = mine(third).get("registrationId").asString();
		JsonNode thirdBranch = read(review(advisorToken(), thirdId)).get("branchReviews").get(0);
		assertThat(post(advisorToken(), "/" + thirdId + "/approve", etag(thirdId),
				link(thirdBranch, "customerId", match.toString())))
			.hasStatus(HttpStatus.CONFLICT);
		// Un cliente que no existe o una sucursal que no es del registro, tampoco
		assertThat(post(advisorToken(), "/" + thirdId + "/approve", etag(thirdId),
				link(thirdBranch, "customerId", UUID.randomUUID().toString())))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(post(advisorToken(), "/" + thirdId + "/approve", etag(thirdId),
				link(ownerBranch, "customerId", match.toString())))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
	}

	/** El barrio es opcional: sin él, el del ERP se queda como está y no es un cambio. */
	@Test
	void withoutANeighborhoodTheErpOneStays() {
		String taxId = taxId();
		UUID match = erpCustomer(taxId, "Carrera 9 # 9-9");
		jdbc.update("update customers.customer set zone = 'Norte' where customer_id = ?", match);
		String customer = register(taxId);
		String registrationId = mine(customer).get("registrationId").asString();
		jdbc.update("update customers.business_registration_branch set neighborhood = null"
				+ " where business_registration_id = ?::uuid", registrationId);
		JsonNode branch = read(review(advisorToken(), registrationId)).get("branchReviews").get(0);
		assertThat(branch.get("changedFields").valueStream().map(JsonNode::asString)).doesNotContain("neighborhood");

		assertThat(post(advisorToken(), "/" + registrationId + "/approve", etag(registrationId),
				link(branch, "customerId", match.toString())))
			.hasStatus(HttpStatus.NO_CONTENT);

		assertThat(jdbc.queryForObject("select zone from customers.customer where customer_id = ?", String.class, match))
			.isEqualTo("Norte");
	}

	@Test
	void aNewBusinessGoesToCreditThatApprovesItWithTheErpCode() {
		String taxId = taxId();
		String customer = register(taxId);
		String registrationId = mine(customer).get("registrationId").asString();
		JsonNode branch = read(review(advisorToken(), registrationId)).get("branchReviews").get(0);
		String billing = token(user(UserType.INTERNAL), "billing");
		String erpCode = "N-" + UUID.randomUUID().toString().substring(0, 8);

		// CA7: el asesor lo pasa a cartera; cartera no lo puede pasar ni aprobar los pendientes
		assertThat(post(billing, "/" + registrationId + "/send-to-credit", etag(registrationId), null))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(post(billing, "/" + registrationId + "/approve", etag(registrationId),
				link(branch, "erpCode", erpCode)))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(post(advisorToken(), "/" + registrationId + "/send-to-credit", etag(registrationId), null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mine(customer).get("status").asString()).isEqualTo("new_customer");
		assertThat(events.stream(NewCustomerSentToCredit.class)
			.filter(event -> event.registrationId().toString().equals(registrationId))).hasSize(1);
		assertThat(read(list(billing, "")).get("items").get(0).get("registrationId").asString())
			.isEqualTo(registrationId);

		// Cartera lo crea en el ERP y aprueba con el código que le dio
		assertThat(post(billing, "/" + registrationId + "/approve", etag(registrationId),
				link(branch, "erpCode", erpCode)))
			.hasStatus(HttpStatus.NO_CONTENT);
		UUID created = jdbc.queryForObject(
				"select customer_id from customers.customer where erp_code = ? and agency_id = ? and tax_id = ?"
						+ " and zone = 'Centro'",
				UUID.class, erpCode, agency, taxId);
		assertThat(mine(customer).get("branches").get(0).get("customerId").asString()).isEqualTo(created.toString());
		assertThat(jdbc.queryForObject(
				"select count(*) from customers.erp_change where customer_id = ? and change_type = 'new_customer'",
				Integer.class, created)).isEqualTo(1);
	}

	@Test
	void rejectingLeavesTheReasonAndAnApprovedOneIsRevoked() {
		String taxId = taxId();
		UUID match = erpCustomer(taxId, "Calle 1 # 2-3");
		String customer = register(taxId);
		String registrationId = mine(customer).get("registrationId").asString();

		// CA9: rechazo con motivo
		assertThat(post(advisorToken(), "/" + registrationId + "/reject", etag(registrationId), "{}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(post(advisorToken(), "/" + registrationId + "/reject", etag(registrationId),
				"{\"note\": \"El documento no corresponde al negocio\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		JsonNode rejected = mine(customer);
		assertThat(rejected.get("status").asString()).isEqualTo("rejected");
		assertThat(rejected.get("reviewNote").asString()).isEqualTo("El documento no corresponde al negocio");

		// Si vuelve a registrarse y lo aprueban, retirarlo lo deja revocado
		String again = register(taxId);
		String againId = mine(again).get("registrationId").asString();
		JsonNode branch = read(review(advisorToken(), againId)).get("branchReviews").get(0);
		assertThat(post(advisorToken(), "/" + againId + "/approve", etag(againId),
				link(branch, "customerId", match.toString())))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(post(advisorToken(), "/" + againId + "/reject", etag(againId),
				"{\"note\": \"Cerró el negocio\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mine(again).get("status").asString()).isEqualTo("revoked");
		assertThat(events.stream(BusinessRegistrationRejected.class)
			.filter(event -> event.registrationId().toString().equals(againId))
			.map(BusinessRegistrationRejected::revoked)).containsExactly(true);
	}

}
