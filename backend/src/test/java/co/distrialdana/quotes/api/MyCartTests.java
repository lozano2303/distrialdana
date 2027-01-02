package co.distrialdana.quotes.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
 * HU-QUO-001: el carrito aparta cajas de la agencia que atiende la sucursal (12-ux-ui/cart.md). Cada prueba arma su
 * catálogo y sus clientes. Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class MyCartTests {

	private static final String CART = "/api/v1/quotes/carts/me";

	private static final int NORTH = 1;

	private static final int SOUTH = 2;

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private TestSessions testSessions;

	@Autowired
	private MutableClock clock;

	@Autowired
	private JsonMapper json;

	private String tag;

	private long segmentId;

	private long brandId;

	private UUID oats;

	private UUID soap;

	/** Un cliente con una sucursal en el norte y otra en el sur, y otro con una sola en el norte. */
	private Shopper both;

	private Shopper single;

	/** Un cliente con su token y sus sucursales. */
	private record Shopper(UUID userId, String token, List<UUID> branches) {
	}

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		tag = "qc" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
		Integer line = jdbc.queryForObject("select min(product_line_id) from catalog.product_line", Integer.class);
		long category = id("insert into catalog.category (product_line_id, name) values (?, ?) returning category_id",
				line, "Categoría " + tag);
		segmentId = id("insert into catalog.segment (category_id, name) values (?, ?) returning segment_id", category,
				"Segmento " + tag);
		long partner = id("insert into catalog.partner (product_line_id, name) values (?, ?) returning partner_id",
				line, "Aliado " + tag);
		brandId = id("insert into catalog.brand (partner_id, name) values (?, ?) returning brand_id", partner,
				"Marca " + tag);
		oats = presentation("Galletas de avena", 10, 4);
		soap = presentation("Jabón de barra", 10, 10);
		both = shopper(NORTH, SOUTH);
		single = shopper(NORTH);
	}

	private long id(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	private UUID presentation(String name, int north, int south) {
		String key = UUID.randomUUID().toString().substring(0, 8);
		UUID product = jdbc.queryForObject("""
				insert into catalog.product (brand_id, segment_id, commercial_name, slug) values (?, ?, ?, ?)
				returning product_id""", UUID.class, brandId, segmentId, name, "p-" + tag + key);
		UUID presentation = jdbc.queryForObject("""
				insert into catalog.presentation (product_id, reference, short_name, units_per_box)
				values (?, ?, 'PRES X6', 12) returning presentation_id""", UUID.class, product, "R-" + key);
		jdbc.update("""
				insert into catalog.presentation_stock (presentation_id, agency_id, boxes_in_stock)
				values (?, ?, ?), (?, ?, ?)""", presentation, NORTH, north, presentation, SOUTH, south);
		return presentation;
	}

	private Shopper shopper(int... agencies) {
		UUID owner = UUID.randomUUID();
		String token = token(owner, "customer");
		UUID registration = registration(owner, "approved");
		List<UUID> branches = new ArrayList<>();
		for (int agency : agencies) {
			UUID customer = jdbc.queryForObject("""
					insert into customers.customer (erp_code, business_name, agency_id) values (?, 'Tienda de Ejemplo', ?)
					returning customer_id""", UUID.class, "C-" + UUID.randomUUID().toString().substring(0, 8), agency);
			jdbc.update("""
					insert into customers.business_registration_branch (business_registration_id, address, municipality_id,
					  customer_id) values (?, ?, (select min(municipality_id) from locations.municipality), ?)""",
					registration, "Calle 1 # 2-" + agency, customer);
			branches.add(customer);
		}
		return new Shopper(owner, token, List.copyOf(branches));
	}

	private UUID registration(UUID owner, String status) {
		boolean reviewed = !"pending".equals(status);
		return jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name, business_name,
				  phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', ?, 'Comercializadora de Ejemplo', 'Tienda de Ejemplo', '3000000000',
				  'tienda@example.com', cast(? as customers.registration_status_enum), ?, ?)
				returning business_registration_id""", UUID.class, owner,
				"7" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L) + "-1", status,
				reviewed ? UUID.randomUUID() : null, reviewed ? Timestamp.from(clock.instant()) : null);
	}

	private String token(UUID userId, String role) {
		return "Bearer " + testSessions.issue(userId, List.of(role), clock.instant());
	}

	private MvcTestResult send(HttpMethod method, String path, String token, String ifMatch, String body) {
		var request = mvc.method(method).uri(CART + path);
		if (token != null) {
			request = request.header(HttpHeaders.AUTHORIZATION, token);
		}
		if (ifMatch != null) {
			request = request.header(HttpHeaders.IF_MATCH, ifMatch);
		}
		if (body != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return request.exchange();
	}

	private MvcTestResult get(Shopper shopper) {
		return send(HttpMethod.GET, "", shopper.token(), null, null);
	}

	/** Cambia el carrito con el ETag que tiene ahora. */
	private MvcTestResult change(HttpMethod method, String path, Shopper shopper, String body) {
		return send(method, path, shopper.token(), get(shopper).getResponse().getHeader(HttpHeaders.ETAG), body);
	}

	private MvcTestResult put(Shopper shopper, UUID presentation, Object boxes) {
		return change(HttpMethod.PUT, "/items/" + presentation, shopper, "{\"boxes\": " + boxes + "}");
	}

	private MvcTestResult branch(Shopper shopper, UUID customerId) {
		return change(HttpMethod.PUT, "/branch", shopper, "{\"customerId\": \"" + customerId + "\"}");
	}

	private JsonNode read(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private JsonNode item(JsonNode cart, UUID presentation) {
		return cart.get("items")
			.valueStream()
			.filter(item -> item.get("presentationId").asString().equals(presentation.toString()))
			.findFirst()
			.orElseThrow();
	}

	private void assertProblem(MvcTestResult result, HttpStatus status, String code) {
		assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
	}

	/** Las cajas apartadas y vigentes de esa presentación en esa agencia. */
	private int reserved(UUID presentation, int agency) {
		return jdbc.queryForObject("""
				select coalesce(sum(boxes), 0) from catalog.stock_reservation
				where presentation_id = ? and agency_id = ? and (status = 'in_review' or expires_at > ?)""",
				Integer.class, presentation, agency, Timestamp.from(clock.instant()));
	}

	private Instant expiresAt(JsonNode cart) {
		return Instant.parse(cart.get("reservationExpiresAt").asString());
	}

	// ------------------------------------------------------------------ agregar

	@Test
	void theFirstLookIsAnEmptyCartForTheOnlyBranch() {
		MvcTestResult seen = get(single);
		JsonNode cart = read(seen);
		assertThat(seen.getResponse().getHeader(HttpHeaders.ETAG)).isEqualTo("\"0\"");
		assertThat(cart.get("items").size()).isZero();
		assertThat(cart.get("totalBoxes").asInt()).isZero();
		assertThat(cart.get("reservationExpiresAt").isNull()).isTrue();
		assertThat(cart.get("branch").get("customerId").asString()).isEqualTo(single.branches().getFirst().toString());
		assertThat(cart.get("branch").get("agencyId").asInt()).isEqualTo(NORTH);
		assertThat(cart.get("branch").get("address").asString()).isEqualTo("Calle 1 # 2-1");
		assertThat(cart.get("branch").get("municipalityName").asString()).isNotBlank();
		// Con varias sucursales, no se escoge por el cliente
		assertThat(read(get(both)).get("branch").isNull()).isTrue();
		assertThat(jdbc.queryForObject("select count(*) from quotes.cart where app_user_id = ?", Integer.class,
				single.userId())).isZero();
	}

	@Test
	void addingReservesTheBoxesForFiveMinutes() {
		JsonNode cart = read(put(single, oats, 2));

		JsonNode line = item(cart, oats);
		assertThat(line.get("productName").asString()).isEqualTo("Galletas de avena");
		assertThat(line.get("boxes").asInt()).isEqualTo(2);
		assertThat(line.get("status").asString()).isEqualTo("reserved");
		assertThat(line.get("maxBoxes").asInt()).isEqualTo(10);
		assertThat(line.get("imageUrl").isNull()).isTrue();
		assertThat(cart.get("totalBoxes").asInt()).isEqualTo(2);
		assertThat(cart.get("adjustments").size()).isZero();
		Instant now = Instant.parse(cart.get("serverTime").asString());
		assertThat(Duration.between(now, expiresAt(cart))).isEqualTo(Duration.ofMinutes(5));
		assertThat(reserved(oats, NORTH)).isEqualTo(2);
		assertThat(reserved(oats, SOUTH)).isZero();

		// Poner otra cantidad en la misma presentación no crea otra línea
		JsonNode more = read(put(single, oats, 5));
		assertThat(more.get("items").size()).isEqualTo(1);
		assertThat(reserved(oats, NORTH)).isEqualTo(5);
	}

	@Test
	void theOtherCustomersSeeFewerBoxes() {
		put(single, oats, 7);

		Shopper other = shopper(NORTH);
		assertThat(read(put(other, oats, 1)).get("items").get(0).get("maxBoxes").asInt()).isEqualTo(3);
		MvcTestResult tooMany = put(other, oats, 4);
		assertProblem(tooMany, HttpStatus.CONFLICT, "stock_not_available");
		assertThat(tooMany).bodyJson().extractingPath("$.availableBoxes").isEqualTo(3);
		// Lo que ya tenía queda igual
		assertThat(item(read(get(other)), oats).get("boxes").asInt()).isEqualTo(1);
		assertThat(reserved(oats, NORTH)).isEqualTo(8);
	}

	@Test
	void theQuantityIsAWholeNumberOfBoxesGreaterThanZero() {
		for (Object wrong : List.of(0, -1, "1.5", "null", "\"dos\"", "99999999999")) {
			assertThat(put(single, oats, wrong)).as("%s", wrong).hasStatus(HttpStatus.BAD_REQUEST);
		}
		assertThat(reserved(oats, NORTH)).isZero();
	}

	@Test
	void thereIsACapPerPresentationAndOfDifferentProducts() {
		UUID plenty = presentation("Arroz", 500, 0);
		MvcTestResult tooMany = put(single, plenty, 51);
		assertProblem(tooMany, HttpStatus.UNPROCESSABLE_CONTENT, "box_limit_exceeded");
		assertThat(tooMany).bodyJson().extractingPath("$.maxBoxes").isEqualTo(50);
		assertThat(item(read(put(single, plenty, 50)), plenty).get("maxBoxes").asInt()).isEqualTo(50);

		UUID cart = jdbc.queryForObject("select cart_id from quotes.cart where app_user_id = ?", UUID.class,
				single.userId());
		for (int i = 0; i < 99; i++) {
			jdbc.update("insert into quotes.cart_item (cart_id, presentation_id, boxes) values (?, ?, 1)", cart,
					presentation("Relleno " + i, 1, 1));
		}
		assertProblem(put(single, oats, 1), HttpStatus.UNPROCESSABLE_CONTENT, "cart_full");
		assertThat(put(single, plenty, 49)).hasStatusOk();
	}

	@Test
	void aProductThatIsNotInTheCatalogCannotBeAdded() {
		assertThat(put(single, UUID.randomUUID(), 1)).hasStatus(HttpStatus.NOT_FOUND);
		jdbc.update("update catalog.presentation set is_active = false where presentation_id = ?", oats);
		assertThat(put(single, oats, 1)).hasStatus(HttpStatus.NOT_FOUND);
	}

	// ------------------------------------------------------------------ quién puede

	@Test
	void onlyCustomersHaveACart() {
		assertThat(send(HttpMethod.GET, "", null, null, null)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(send(HttpMethod.GET, "", token(UUID.randomUUID(), "sales_advisor"), null, null))
			.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void withoutAnApprovedBusinessNothingIsReserved() {
		for (String status : List.of("pending", "rejected", "revoked")) {
			UUID owner = UUID.randomUUID();
			Shopper waiting = new Shopper(owner, token(owner, "customer"), List.of());
			registration(owner, status);
			assertThat(read(get(waiting)).get("branch").isNull()).isTrue();
			assertProblem(put(waiting, oats, 1), HttpStatus.CONFLICT, "registration_not_approved");
		}
		assertThat(reserved(oats, NORTH)).isZero();
	}

	@Test
	void aDisabledInactiveOrSuspendedBranchCannotReserve() {
		Map<String, String> blocks = new LinkedHashMap<>();
		blocks.put("""
				update customers.business_registration_branch set disabled_at = now(), disabled_by = uuidv7(),
				  disabled_reason = 'Cerró' where customer_id = ?""", "deshabilitada");
		blocks.put("update customers.customer set is_active = false, deactivated_at = now() where customer_id = ?",
				"inactiva");
		blocks.put("""
				insert into customers.customer_reservation_suspension (customer_id, reason)
				values (?, 'Posible orden falsa')""", "Tu cuenta no puede apartar cajas por ahora");
		blocks.forEach((sql, reason) -> {
			Shopper blocked = shopper(NORTH);
			put(blocked, oats, 1);
			Instant expires = expiresAt(read(get(blocked)));
			jdbc.update(sql, blocked.branches().getFirst());

			MvcTestResult rejected = put(blocked, oats, 2);
			assertProblem(rejected, HttpStatus.CONFLICT, "branch_cannot_reserve");
			assertThat(rejected).bodyJson().extractingPath("$.detail").asString().contains(reason);
			assertProblem(change(HttpMethod.POST, "/reserve", blocked, null), HttpStatus.CONFLICT,
					"branch_cannot_reserve");
			JsonNode cart = read(get(blocked));
			assertThat(cart.get("branch").get("canReserve").asBoolean()).isFalse();
			// No la puede renovar, pero sí quitar lo suyo
			assertThat(expiresAt(cart)).isEqualTo(expires);
			assertThat(read(change(HttpMethod.DELETE, "/items/" + oats, blocked, null)).get("items").size()).isZero();
		});
		assertThat(reserved(oats, NORTH)).isZero();
	}

	// ------------------------------------------------------------------ la sucursal

	@Test
	void withSeveralBranchesOneIsChosenFirst() {
		assertProblem(put(both, oats, 1), HttpStatus.CONFLICT, "branch_required");

		JsonNode cart = read(branch(both, both.branches().get(1)));
		assertThat(cart.get("branch").get("agencyId").asInt()).isEqualTo(SOUTH);
		put(both, oats, 1);
		assertThat(reserved(oats, SOUTH)).isEqualTo(1);
		assertThat(reserved(oats, NORTH)).isZero();
		// La sucursal de otra cuenta responde como si no existiera
		assertProblem(branch(both, single.branches().getFirst()), HttpStatus.NOT_FOUND, "branch_not_found");
	}

	@Test
	void changingToAnotherAgencyMovesTheBoxesAndSaysWhatWasAdjusted() {
		branch(both, both.branches().get(0));
		put(both, oats, 6);
		put(both, soap, 3);

		JsonNode cart = read(branch(both, both.branches().get(1)));

		assertThat(reserved(oats, NORTH)).isZero();
		assertThat(reserved(soap, NORTH)).isZero();
		assertThat(reserved(oats, SOUTH)).isEqualTo(4);
		assertThat(reserved(soap, SOUTH)).isEqualTo(3);
		assertThat(item(cart, oats).get("boxes").asInt()).isEqualTo(4);
		assertThat(cart.get("adjustments").size()).isEqualTo(1);
		JsonNode adjusted = cart.get("adjustments").get(0);
		assertThat(adjusted.get("productName").asString()).isEqualTo("Galletas de avena");
		assertThat(adjusted.get("previousBoxes").asInt()).isEqualTo(6);
		assertThat(adjusted.get("boxes").asInt()).isEqualTo(4);
		// Al consultar ya no se repite
		assertThat(read(get(both)).get("adjustments").size()).isZero();
	}

	@Test
	void changingToABranchOfTheSameAgencyOnlyRenews() {
		Shopper twoInTheNorth = shopper(NORTH, NORTH);
		branch(twoInTheNorth, twoInTheNorth.branches().get(0));
		put(twoInTheNorth, oats, 6);
		clock.advance(Duration.ofMinutes(3));

		JsonNode cart = read(branch(twoInTheNorth, twoInTheNorth.branches().get(1)));

		assertThat(cart.get("adjustments").size()).isZero();
		assertThat(reserved(oats, NORTH)).isEqualTo(6);
		assertThat(expiresAt(cart)).isEqualTo(Instant.parse(cart.get("serverTime").asString()).plusSeconds(300));
	}

	@Test
	void whenTheErpMovesTheBranchTheNextChangeFollowsTheNewAgency() {
		put(single, soap, 2);
		jdbc.update("update customers.customer set agency_id = ? where customer_id = ?", SOUTH,
				single.branches().getFirst());

		read(put(single, oats, 1));

		assertThat(reserved(soap, NORTH)).isZero();
		assertThat(reserved(soap, SOUTH)).isEqualTo(2);
		assertThat(reserved(oats, SOUTH)).isEqualTo(1);
	}

	// ------------------------------------------------------------------ el reloj

	@Test
	void anyChangeRenewsTheWholeCartAndLookingDoesNot() {
		put(single, oats, 2);
		clock.advance(Duration.ofMinutes(3));
		Instant before = expiresAt(read(get(single)));
		assertThat(expiresAt(read(get(single)))).isEqualTo(before);

		read(put(single, soap, 1));

		assertThat(jdbc.queryForList("""
				select distinct r.expires_at from catalog.stock_reservation r join quotes.cart c using (cart_id)
				where c.app_user_id = ?""", Timestamp.class, single.userId())).hasSize(1)
			.allMatch(expires -> expires.toInstant().isAfter(before));
		// Quitar también la renueva
		clock.advance(Duration.ofMinutes(2));
		JsonNode cart = read(change(HttpMethod.DELETE, "/items/" + soap, single, null));
		assertThat(expiresAt(cart)).isEqualTo(Instant.parse(cart.get("serverTime").asString()).plusSeconds(300));
		assertThat(reserved(soap, NORTH)).isZero();
	}

	@Test
	void afterFiveMinutesTheBoxesAreFreeButTheProductsStay() {
		put(single, oats, 8);
		clock.advance(Duration.ofMinutes(5));

		JsonNode cart = read(get(single));
		assertThat(cart.get("reservationExpiresAt").isNull()).isTrue();
		assertThat(item(cart, oats).get("status").asString()).isEqualTo("not_reserved");
		assertThat(item(cart, oats).get("boxes").asInt()).isEqualTo(8);
		assertThat(cart.get("totalBoxes").asInt()).isEqualTo(8);
		// El worker no ha pasado y otro cliente ya las puede tomar
		assertThat(put(shopper(NORTH), oats, 9)).hasStatusOk();
		assertThat(item(read(get(single)), oats).get("maxBoxes").asInt()).isEqualTo(1);
	}

	@Test
	void reservingAgainTakesWhatIsLeftAndSaysIt() {
		UUID rice = presentation("Arroz", 3, 3);
		put(single, oats, 8);
		put(single, soap, 2);
		put(single, rice, 3);
		clock.advance(Duration.ofMinutes(6));
		Shopper other = shopper(NORTH);
		put(other, oats, 9);
		put(other, rice, 3);

		JsonNode cart = read(change(HttpMethod.POST, "/reserve", single, null));

		assertThat(item(cart, oats).get("boxes").asInt()).isEqualTo(1);
		assertThat(item(cart, soap).get("status").asString()).isEqualTo("reserved");
		assertThat(item(cart, rice).get("status").asString()).isEqualTo("sold_out");
		assertThat(item(cart, rice).get("boxes").asInt()).isEqualTo(3);
		assertThat(cart.get("totalBoxes").asInt()).isEqualTo(3);
		assertThat(cart.get("adjustments").valueStream().map(a -> a.get("productName").asString() + " "
				+ a.get("previousBoxes").asInt() + " → " + a.get("boxes").asInt())).containsExactlyInAnyOrder(
						"Galletas de avena 8 → 1", "Arroz 3 → 0");

		// Cuando vuelve a haber, se puede apartar otra vez sin perder lo que ya tenía
		change(HttpMethod.DELETE, "/items/" + rice, other, null);
		assertThat(item(read(get(single)), rice).get("status").asString()).isEqualTo("not_reserved");
		JsonNode again = read(change(HttpMethod.POST, "/reserve", single, null));
		assertThat(item(again, rice).get("status").asString()).isEqualTo("reserved");
		assertThat(reserved(rice, NORTH)).isEqualTo(3);
	}

	@Test
	void aChangeAfterItExpiredReservesTheWholeCartAgain() {
		put(single, oats, 8);
		clock.advance(Duration.ofMinutes(6));
		put(shopper(NORTH), oats, 5);

		JsonNode cart = read(put(single, soap, 1));
		assertThat(item(cart, oats).get("boxes").asInt()).isEqualTo(5);
		assertThat(cart.get("adjustments").size()).isEqualTo(1);

		// Si justo lo que toca no alcanza, no cambia nada
		clock.advance(Duration.ofMinutes(6));
		put(shopper(NORTH), oats, 8);
		MvcTestResult rejected = put(single, oats, 6);
		assertProblem(rejected, HttpStatus.CONFLICT, "stock_not_available");
		assertThat(rejected).bodyJson().extractingPath("$.availableBoxes").isEqualTo(2);
		JsonNode after = read(get(single));
		assertThat(after.get("reservationExpiresAt").isNull()).isTrue();
		assertThat(item(after, oats).get("boxes").asInt()).isEqualTo(5);
	}

	/** La importación baja el stock por debajo de lo apartado: la reserva se respeta y para los demás está agotada. */
	@Test
	void aLowerStockRespectsWhatWasReserved() {
		put(single, oats, 6);
		jdbc.update("update catalog.presentation_stock set boxes_in_stock = 2 where presentation_id = ? and agency_id = ?",
				oats, NORTH);

		assertThat(item(read(get(single)), oats).get("status").asString()).isEqualTo("reserved");
		assertProblem(put(shopper(NORTH), oats, 1), HttpStatus.CONFLICT, "stock_not_available");
		// Cambiar otra cosa tampoco se las quita
		read(put(single, soap, 1));
		assertThat(reserved(oats, NORTH)).isEqualTo(6);
		assertThat(read(change(HttpMethod.POST, "/reserve", single, null)).get("adjustments").size()).isZero();
		assertThat(item(read(get(single)), oats).get("maxBoxes").asInt()).isEqualTo(6);
		// Puede rebajar, pero no pedir más
		assertThat(put(single, oats, 5)).hasStatusOk();
		MvcTestResult more = put(single, oats, 6);
		assertProblem(more, HttpStatus.CONFLICT, "stock_not_available");
		assertThat(more).bodyJson().extractingPath("$.availableBoxes").isEqualTo(5);
	}

	@Test
	void aProductThatLeftTheCatalogStaysInTheListWithoutBoxes() {
		put(single, oats, 2);
		jdbc.update("update catalog.presentation set is_active = false where presentation_id = ?", oats);

		JsonNode cart = read(get(single));
		assertThat(item(cart, oats).get("status").asString()).isEqualTo("unavailable");
		assertThat(item(cart, oats).get("maxBoxes").asInt()).isZero();
		assertThat(cart.get("totalBoxes").asInt()).isZero();

		// Con el siguiente cambio se sueltan sus cajas
		read(put(single, soap, 1));
		assertThat(reserved(oats, NORTH)).isZero();
		assertThat(read(get(single)).get("items").size()).isEqualTo(2);
	}

	// ------------------------------------------------------------------ quitar

	@Test
	void emptyingTheCartReleasesEverythingAndKeepsTheBranch() {
		branch(both, both.branches().get(1));
		put(both, oats, 2);
		put(both, soap, 2);

		JsonNode cart = read(change(HttpMethod.DELETE, "/items", both, null));

		assertThat(cart.get("items").size()).isZero();
		assertThat(cart.get("reservationExpiresAt").isNull()).isTrue();
		assertThat(cart.get("branch").get("agencyId").asInt()).isEqualTo(SOUTH);
		assertThat(reserved(oats, SOUTH) + reserved(soap, SOUTH)).isZero();
		assertThat(change(HttpMethod.DELETE, "/items/" + oats, both, null)).hasStatus(HttpStatus.NOT_FOUND);
	}

	// ------------------------------------------------------------------ dos pestañas y dos clientes

	@Test
	void anOldTabDoesNotOverwriteTheNewOne() {
		String old = get(single).getResponse().getHeader(HttpHeaders.ETAG);
		put(single, oats, 2);

		assertThat(send(HttpMethod.PUT, "/items/" + oats, single.token(), old, "{\"boxes\": 1}"))
			.hasStatus(HttpStatus.PRECONDITION_FAILED);
		assertThat(send(HttpMethod.PUT, "/items/" + oats, single.token(), null, "{\"boxes\": 1}"))
			.hasStatus(HttpStatus.PRECONDITION_REQUIRED);
		assertThat(reserved(oats, NORTH)).isEqualTo(2);
	}

	/** RNF-CON-01: 20 clientes piden a la vez y se apartan exactamente las 10 cajas que hay. */
	@Test
	void theLastBoxIsNeverReservedTwice() throws Exception {
		List<Shopper> crowd = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			crowd.add(shopper(NORTH));
		}
		List<MvcTestResult> results = atTheSameTime(crowd.stream()
			.<Callable<MvcTestResult>>map(
					s -> () -> send(HttpMethod.PUT, "/items/" + oats, s.token(), "\"0\"", "{\"boxes\": 1}"))
			.toList());

		assertThat(results).filteredOn(r -> r.getResponse().getStatus() == 200).hasSize(10);
		assertThat(results).filteredOn(r -> r.getResponse().getStatus() == 409).hasSize(10);
		assertThat(reserved(oats, NORTH)).isEqualTo(10);
	}

	/** El mismo cliente toca dos veces a la vez: una sola gana y no se suma de más. */
	@Test
	void twoFirstClicksAtOnceLeaveOneCart() throws Exception {
		Callable<MvcTestResult> click = () -> send(HttpMethod.PUT, "/items/" + oats, single.token(), "\"0\"",
				"{\"boxes\": 3}");
		List<MvcTestResult> results = atTheSameTime(List.of(click, click));

		assertThat(results.stream().map(r -> r.getResponse().getStatus())).containsExactlyInAnyOrder(200, 412);
		assertThat(reserved(oats, NORTH)).isEqualTo(3);
	}

	/** Dos clientes se cambian de agencia en sentido contrario: ninguno se queda esperando al otro. */
	@Test
	void crossedAgencyChangesDoNotDeadlock() throws Exception {
		Shopper other = shopper(NORTH, SOUTH);
		branch(both, both.branches().get(0));
		branch(other, other.branches().get(1));
		for (Shopper shopper : List.of(both, other)) {
			put(shopper, oats, 2);
			put(shopper, soap, 2);
		}
		for (int turn = 0; turn < 10; turn++) {
			int side = turn % 2;
			List<MvcTestResult> results = atTheSameTime(List.of(() -> branch(both, both.branches().get(1 - side)),
					() -> branch(other, other.branches().get(side))));
			assertThat(results).allSatisfy(result -> assertThat(result).hasStatusOk());
		}
		assertThat(reserved(oats, NORTH) + reserved(oats, SOUTH)).isEqualTo(4);
	}

	/** Si otra transacción tiene el stock bloqueado, se espera poco y se responde 409, no un error del servidor. */
	@Test
	void aLongLockAnswersWithAConflict() throws Exception {
		whileLocked(oats, () -> assertProblem(put(single, oats, 1), HttpStatus.CONFLICT, "conflict"));
		assertThat(put(single, oats, 1)).hasStatusOk();
	}

	/** Lo agotado no hace fila: con muchos clientes detrás de la última caja, la fila dejaba a la API sin conexiones. */
	@Test
	void aSoldOutProductIsRejectedWithoutWaiting() throws Exception {
		put(shopper(NORTH), oats, 10);

		whileLocked(oats, () -> {
			MvcTestResult rejected = put(single, oats, 1);
			assertProblem(rejected, HttpStatus.CONFLICT, "stock_not_available");
			assertThat(rejected).bodyJson().extractingPath("$.availableBoxes").isEqualTo(0);
		});
		assertThat(read(get(single)).get("items").size()).isZero();
	}

	/** Al volver a reservar, un producto agotado no frena a los que sí tienen cajas. */
	@Test
	void reservingAgainDoesNotWaitForWhatIsSoldOut() throws Exception {
		put(single, oats, 2);
		put(single, soap, 2);
		clock.advance(Duration.ofMinutes(6));
		put(shopper(NORTH), oats, 10);

		whileLocked(oats, () -> {
			JsonNode cart = read(change(HttpMethod.POST, "/reserve", single, null));
			assertThat(item(cart, oats).get("status").asString()).isEqualTo("sold_out");
			assertThat(item(cart, soap).get("status").asString()).isEqualTo("reserved");
		});
		assertThat(reserved(oats, NORTH)).isEqualTo(10);
	}

	/** Corre algo mientras otra transacción tiene bloqueado el stock de esa presentación. */
	private void whileLocked(UUID presentation, Runnable action) throws Exception {
		try (Connection connection = dataSource.getConnection()) {
			connection.setAutoCommit(false);
			try (PreparedStatement lock = connection
				.prepareStatement("select 1 from catalog.presentation_stock where presentation_id = ? for update")) {
				lock.setObject(1, presentation);
				lock.execute();
				action.run();
			}
			finally {
				connection.rollback();
			}
		}
	}

	private static List<MvcTestResult> atTheSameTime(List<Callable<MvcTestResult>> calls) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService pool = Executors.newFixedThreadPool(calls.size())) {
			List<Future<MvcTestResult>> futures = calls.stream().map(call -> pool.submit(() -> {
				start.await();
				return call.call();
			})).toList();
			start.countDown();
			List<MvcTestResult> results = new ArrayList<>();
			for (Future<MvcTestResult> future : futures) {
				results.add(future.get(60, TimeUnit.SECONDS));
			}
			return results;
		}
	}

}
