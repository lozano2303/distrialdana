package co.distrialdana.catalog.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * El stock es de cada agencia (12-ux-ui/cart.md): lo agotado y las cajas disponibles son los de la agencia que atiende
 * la sucursal, y un cliente no ve las cajas de una agencia que no es la suya. Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = { "spring.flyway.enabled=true", "distrialdana.catalog.cache-ttl=0s" })
@AutoConfigureMockMvc
class AgencyStockTests {

	private static final String BASE = "/api/v1/catalog";

	private static final int NORTH = 1;

	private static final int SOUTH = 2;

	private static final int OTHER = 3;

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

	private String tag;

	private String slug;

	private UUID productId;

	/** 7 cajas en el norte, 2 en el sur y ninguna en la otra. */
	private UUID presentationId;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		tag = "ag" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
		slug = "galletas-" + tag;
		Integer line = jdbc.queryForObject("select min(product_line_id) from catalog.product_line", Integer.class);
		long category = id("insert into catalog.category (product_line_id, name) values (?, ?) returning category_id",
				line, "Galletería " + tag);
		long segment = id("insert into catalog.segment (category_id, name) values (?, ?) returning segment_id",
				category, "Dulces " + tag);
		long partner = id("insert into catalog.partner (product_line_id, name) values (?, ?) returning partner_id",
				line, "Aliado " + tag);
		long brand = id("insert into catalog.brand (partner_id, name) values (?, ?) returning brand_id", partner,
				"Marca " + tag);
		productId = jdbc.queryForObject("""
				insert into catalog.product (brand_id, segment_id, commercial_name, slug) values (?, ?, ?, ?)
				returning product_id""", UUID.class, brand, segment, "Galletas " + tag, slug);
		presentationId = jdbc.queryForObject("""
				insert into catalog.presentation (product_id, reference, short_name, units_per_box)
				values (?, ?, 'GALL X6', 24) returning presentation_id""", UUID.class, productId, "R-" + tag);
		stock(NORTH, 7);
		stock(SOUTH, 2);
	}

	private long id(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	private void stock(int agency, int boxes) {
		jdbc.update("insert into catalog.presentation_stock (presentation_id, agency_id, boxes_in_stock) values (?, ?, ?)",
				presentationId, agency, boxes);
	}

	private void reserve(int agency, int boxes) {
		jdbc.update("""
				insert into catalog.stock_reservation (presentation_id, agency_id, status, cart_id, app_user_id, boxes,
				  expires_at) values (?, ?, 'in_cart', ?, ?, ?, ?)""", presentationId, agency, UUID.randomUUID(),
				UUID.randomUUID(), boxes, Timestamp.from(clock.instant().plusSeconds(60)));
	}

	private String token(UUID userId, String role) {
		return "Bearer " + testSessions.issue(userId, List.of(role), clock.instant());
	}

	/** Un cliente aprobado con una sucursal en cada una de esas agencias. */
	private UUID customerOf(int... agencies) {
		UUID owner = UUID.randomUUID();
		testSessions.issue(owner, List.of("customer"), clock.instant());
		UUID registration = jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name, business_name,
				  phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', ?, 'Comercializadora de Ejemplo', 'Tienda de Ejemplo', '3000000000',
				  'tienda@example.com', 'approved', ?, now()) returning business_registration_id""", UUID.class, owner,
				"8" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L) + "-1", UUID.randomUUID());
		for (int agency : agencies) {
			UUID customer = jdbc.queryForObject("""
					insert into customers.customer (erp_code, business_name, agency_id) values (?, 'Tienda de Ejemplo', ?)
					returning customer_id""", UUID.class, "A-" + UUID.randomUUID().toString().substring(0, 8), agency);
			jdbc.update("""
					insert into customers.business_registration_branch (business_registration_id, address, municipality_id,
					  customer_id) values (?, 'Calle 1 # 2-3', (select min(municipality_id) from locations.municipality), ?)""",
					registration, customer);
		}
		return owner;
	}

	private MvcTestResult get(String path, String token) {
		var request = mvc.get().uri(BASE + path);
		return (token == null ? request : request.header(HttpHeaders.AUTHORIZATION, token)).exchange();
	}

	private JsonNode read(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private JsonNode detail(String query, String token) {
		return read(get("/product-pages/" + slug + query, token)).get("presentations").get(0);
	}

	@Test
	void aCustomerSeesTheBoxesOfTheAgencyOfTheBranch() {
		String token = token(customerOf(NORTH, SOUTH), "customer");
		reserve(NORTH, 3);

		assertThat(detail("?agencyId=" + NORTH, token).get("availableBoxes").asInt()).isEqualTo(4);
		// Lo reservado en el norte no cambia el sur
		assertThat(detail("?agencyId=" + SOUTH, token).get("availableBoxes").asInt()).isEqualTo(2);
		JsonNode byId = read(get("/products/" + productId + "?agencyId=" + SOUTH, token)).get("presentations").get(0);
		assertThat(byId.get("availableBoxes").asInt()).isEqualTo(2);
		JsonNode one = read(get("/presentations/" + presentationId + "/availability?agencyId=" + SOUTH, token));
		assertThat(one.get("availableBoxes").asInt()).isEqualTo(2);
	}

	@Test
	void soldOutIsAboutTheChosenAgencyOrEveryAgency() {
		String token = token(customerOf(SOUTH), "customer");
		reserve(SOUTH, 2);

		JsonNode south = detail("?agencyId=" + SOUTH, token);
		assertThat(south.get("soldOut").asBoolean()).isTrue();
		assertThat(south.get("availableBoxes").asInt()).isZero();
		assertThat(detail("", token).get("soldOut").asBoolean()).isFalse();

		String list = "/products?q=" + tag;
		assertThat(read(get(list + "&agencyId=" + SOUTH, token)).get("items").get(0).get("soldOut").asBoolean()).isTrue();
		assertThat(read(get(list, token)).get("items").get(0).get("soldOut").asBoolean()).isFalse();
	}

	@Test
	void withoutAnAgencyTheCustomerSeesNoBoxesAndTheStaffSeesTheSum() {
		assertThat(detail("", token(customerOf(NORTH), "customer")).has("availableBoxes")).isFalse();
		assertThat(detail("", null).has("availableBoxes")).isFalse();

		String advisor = token(UUID.randomUUID(), "sales_advisor");
		assertThat(detail("", advisor).get("availableBoxes").asInt()).isEqualTo(9);
		assertThat(detail("?agencyId=" + OTHER, advisor).get("availableBoxes").asInt()).isZero();
		JsonNode all = read(get("/presentations/" + presentationId + "/availability", advisor));
		assertThat(all.get("availableBoxes").asInt()).isEqualTo(9);
	}

	/** Si la importación baja el stock de una agencia por debajo de lo reservado, no le resta a las demás. */
	@Test
	void anAgencyWithMoreReservedThanStockDoesNotSubtractFromTheOthers() {
		reserve(SOUTH, 5);

		assertThat(detail("", token(UUID.randomUUID(), "admin")).get("availableBoxes").asInt()).isEqualTo(7);
	}

	@Test
	void nobodySeesTheBoxesOfAnAgencyThatIsNotTheirs() {
		UUID owner = customerOf(NORTH);
		String token = token(owner, "customer");
		for (String path : List.of("/product-pages/" + slug, "/products/" + productId, "/products",
				"/presentations/" + presentationId + "/availability")) {
			assertThat(get(path + "?agencyId=" + SOUTH, token)).as(path)
				.hasStatus(HttpStatus.FORBIDDEN)
				.bodyJson()
				.extractingPath("$.code")
				.isEqualTo("agency_not_allowed");
			assertThat(get(path + "?agencyId=" + SOUTH, null)).as(path).hasStatus(HttpStatus.UNAUTHORIZED);
		}

		// Una sucursal deshabilitada ya no da derecho a ver su agencia
		jdbc.update("""
				update customers.business_registration_branch b set disabled_at = now(), disabled_by = ?, disabled_reason = 'Cerró'
				from customers.business_registration r where r.business_registration_id = b.business_registration_id
				  and r.app_user_id = ?""", UUID.randomUUID(), owner);
		assertThat(get("/products/" + productId + "?agencyId=" + NORTH, token)).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void theAvailabilityOfACustomerNeedsTheAgency() {
		assertThat(get("/presentations/" + presentationId + "/availability", token(customerOf(NORTH), "customer")))
			.hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.code")
			.isEqualTo("agency_required");
	}

}
