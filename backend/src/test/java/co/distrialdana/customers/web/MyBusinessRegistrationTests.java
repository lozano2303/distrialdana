package co.distrialdana.customers.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.customers.BusinessRegistrationSubmitted;
import co.distrialdana.customers.QuickReviewRequested;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import co.distrialdana.security.service.AccessTokens;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-CUS-002 CA1 a CA4: el cliente registra su negocio desde cero, nunca ve nada del ERP y puede pedir la
 * verificación rápida (Q-017). Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@RecordApplicationEvents
class MyBusinessRegistrationTests {

	private static final String MINE = "/api/v1/customers/me/business-registration";

	private static final String QUICK_REVIEW = MINE + "/quick-review";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private AccessTokens accessTokens;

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

	private int neiva;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		neiva = jdbc.queryForObject("select municipality_id from locations.municipality where dane_code = '41001'",
				Integer.class);
	}

	private UUID user(UserType type) {
		return tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), type,
				"negocio-" + UUID.randomUUID() + "@example.com")).getId());
	}

	private String token(UUID userId, String... roles) {
		return "Bearer " + accessTokens.issue(userId, UUID.randomUUID(), List.of(roles), clock.instant());
	}

	private String customer() {
		return token(user(UserType.CUSTOMER), "customer");
	}

	private String body(String taxId, String branches) {
		return """
				{"documentType": "NIT", "taxId": "%s", "legalName": "Comercializadora de Ejemplo",
				 "businessName": "Tienda de Ejemplo", "phone": "3000000000", "email": "tienda@example.com",
				 "branches": %s}""".formatted(taxId, branches);
	}

	private String branch() {
		return """
				[{"address": "Calle 1 # 2-3", "neighborhood": "Centro", "municipalityId": %d,
				  "latitude": 2.9273, "longitude": -75.2819}]""".formatted(neiva);
	}

	private MvcTestResult register(String token, String json) {
		return mvc.post()
			.uri(MINE)
			.header(HttpHeaders.AUTHORIZATION, token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json)
			.exchange();
	}

	private MvcTestResult mine(String token) {
		return mvc.get().uri(MINE).header(HttpHeaders.AUTHORIZATION, token).exchange();
	}

	private MvcTestResult quickReview(String token) {
		return mvc.post().uri(QUICK_REVIEW).header(HttpHeaders.AUTHORIZATION, token).exchange();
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
	void aCustomerRegistersTheBusinessFromScratch() {
		String token = customer();
		assertThat(mine(token)).hasStatus(HttpStatus.NOT_FOUND);

		// CA1: queda pendiente, con sus sucursales y sin poder reservar todavía
		MvcTestResult created = register(token, body("900111222-3", branch()));
		assertThat(created).hasStatus(HttpStatus.CREATED)
			.bodyJson()
			.hasPathSatisfying("$.status", value -> value.assertThat().isEqualTo("pending"))
			.hasPathSatisfying("$.quickReviewRequested", value -> value.assertThat().isEqualTo(false))
			.hasPathSatisfying("$.branches.length()", value -> value.assertThat().isEqualTo(1))
			.hasPathSatisfying("$.branches[0].municipalityId", value -> value.assertThat().isEqualTo(neiva))
			.hasPathSatisfying("$.branches[0].canReserve", value -> value.assertThat().isEqualTo(false))
			.hasPathSatisfying("$.branches[0].customerId", value -> value.assertThat().isNull());
		String registrationId = read(created).get("registrationId").asString();

		assertThat(mine(token)).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.registrationId", value -> value.assertThat().isEqualTo(registrationId))
			.hasPathSatisfying("$.businessName", value -> value.assertThat().isEqualTo("Tienda de Ejemplo"));
		assertThat(events.stream(BusinessRegistrationSubmitted.class)
			.filter(event -> event.registrationId().toString().equals(registrationId))).hasSize(1);
	}

	@Test
	void aDocumentRevealsNothingFromTheErp() {
		// CA2: un cliente ficticio del ERP con ese NIT y una cuenta ya aprobada con él
		String known = "800" + (100000 + (int) (Math.random() * 899999)) + "-1";
		jdbc.update("""
				insert into customers.customer (erp_code, business_name, tax_id, agency_id, address, phone, email)
				values (?, 'Negocio del ERP', ?, 1, 'Dirección del ERP', '3111111111', 'erp@example.com')""",
				"T-" + UUID.randomUUID().toString().substring(0, 8), known);
		register(customer(), body(known, branch()));

		JsonNode withKnown = read(register(customer(), body(known, branch())));
		JsonNode withUnknown = read(register(customer(), body("700000001-9", branch())));

		// La misma forma y el mismo estado: nada dice si el documento existe, ni sus datos
		assertThat(fields(withKnown)).isEqualTo(fields(withUnknown));
		assertThat(withKnown.get("status").asString()).isEqualTo(withUnknown.get("status").asString())
			.isEqualTo("pending");
		assertThat(withKnown.toString()).doesNotContain("Negocio del ERP", "Dirección del ERP", "erp@example.com",
				"3111111111");
		assertThat(withKnown.get("branches").get(0).get("customerId").isNull()).isTrue();
	}

	private static List<String> fields(JsonNode node) {
		return node.propertyNames().stream().sorted().toList();
	}

	@Test
	void anAccountHasOnlyOneOpenRegistration() {
		String token = customer();
		assertThat(register(token, body("900222333-4", branch()))).hasStatus(HttpStatus.CREATED);
		assertThat(register(token, body("900222333-4", branch()))).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("registration_open"));
	}

	@Test
	void incompleteOrWrongDataIsRejected() {
		String token = customer();
		// Sin sucursales
		assertThat(register(token, body("900333444-5", "[]"))).hasStatus(HttpStatus.BAD_REQUEST);
		// Un municipio que no existe
		assertThat(register(token, body("900333444-5", """
				[{"address": "Calle 1", "municipalityId": 32000}]"""))).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("unknown_municipality"));
		// Latitud sin longitud
		assertThat(register(token, body("900333444-5", """
				[{"address": "Calle 1", "municipalityId": %d, "latitude": 2.9}]""".formatted(neiva))))
			.hasStatus(HttpStatus.BAD_REQUEST);
		// Documento con caracteres raros
		assertThat(register(token, body("<script>", branch()))).hasStatus(HttpStatus.BAD_REQUEST);
		// Nada quedó guardado
		assertThat(mine(token)).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void onlyCustomersRegisterABusiness() {
		assertThat(mvc.post().uri(MINE).contentType(MediaType.APPLICATION_JSON).content(body("900444555-6", branch()))
			.exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
		String internal = token(user(UserType.INTERNAL), "admin");
		assertThat(register(internal, body("900444555-6", branch()))).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mine(internal)).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void theQuickReviewPutsTheRegistrationFirstOnce() {
		String token = customer();
		assertThat(quickReview(token)).hasStatus(HttpStatus.NOT_FOUND);
		String registrationId = read(register(token, body("900555666-7", branch()))).get("registrationId")
			.asString();

		// CA4: pasa de primera y les avisa a los revisores; pedirla otra vez no avisa de nuevo
		assertThat(quickReview(token)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(quickReview(token)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mine(token)).bodyJson()
			.hasPathSatisfying("$.quickReviewRequested", value -> value.assertThat().isEqualTo(true));
		assertThat(events.stream(QuickReviewRequested.class)
			.filter(event -> event.registrationId().toString().equals(registrationId))).hasSize(1);
	}

	@Test
	void aRegistrationThatIsNoLongerPendingCannotAskForAQuickReview() {
		String token = customer();
		String registrationId = read(register(token, body("900666777-8", branch()))).get("registrationId")
			.asString();
		jdbc.update("""
				update customers.business_registration set status = 'rejected', reviewed_at = now(),
				       review_note = 'Datos de prueba' where business_registration_id = ?::uuid""", registrationId);

		assertThat(quickReview(token)).hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("registration_not_pending"));
	}

}
