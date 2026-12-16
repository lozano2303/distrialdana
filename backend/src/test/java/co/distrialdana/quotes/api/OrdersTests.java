package co.distrialdana.quotes.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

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
 * HU-QUO-004: el cliente confirma la cotización como pedido, con la forma de pago y la entrega, y el asesor confirma la
 * otra dirección (12-ux-ui/quote-confirm.md). Cada prueba arma su agencia, su catálogo, sus clientes y sus asesores.
 * Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class OrdersTests {

	private static final String CART = "/api/v1/quotes/carts/me";

	private static final String QUOTES = "/api/v1/quotes/quotes";

	private static final String ORDERS = "/api/v1/quotes/orders";

	private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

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

	private int agency;

	/** Un municipio que atiende la agencia, y otro que no. */
	private int servedTown;

	private int otherTown;

	private UUID oats;

	private UUID soap;

	private Person customer;

	private Person laura;

	private Person pedro;

	private Person admin;

	private record Person(UUID userId, String token, UUID branch) {
	}

	@BeforeEach
	void setUp() {
		clock.set(Instant.now().atZone(COLOMBIA).with(LocalTime.NOON).toInstant());
		tag = "po" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
		servedTown = freeTown();
		agency = jdbc.queryForObject(
				"insert into locations.agency (name, municipality_id) values (?, ?) returning agency_id", Integer.class,
				"Agencia Ficticia " + UUID.randomUUID(), servedTown);
		jdbc.update("insert into locations.agency_coverage (agency_id, municipality_id) values (?, ?)", agency,
				servedTown);
		otherTown = jdbc.queryForObject(
				"select min(municipality_id) from locations.municipality where municipality_id <> ?", Integer.class,
				servedTown);
		Integer line = jdbc.queryForObject("select min(product_line_id) from catalog.product_line", Integer.class);
		long category = id("insert into catalog.category (product_line_id, name) values (?, ?) returning category_id",
				line, "Categoría " + tag);
		long segment = id("insert into catalog.segment (category_id, name) values (?, ?) returning segment_id",
				category, "Segmento " + tag);
		long partner = id("insert into catalog.partner (product_line_id, name) values (?, ?) returning partner_id",
				line, "Aliado " + tag);
		long brand = id("insert into catalog.brand (partner_id, name) values (?, ?) returning brand_id", partner,
				"Marca " + tag);
		oats = presentation(brand, segment, "Galletas de avena");
		soap = presentation(brand, segment, "Jabón de barra");
		customer = shopper();
		laura = staff("sales_advisor", "Laura");
		pedro = staff("sales_advisor", "Pedro");
		admin = staff("admin", "Marta");
	}

	private int freeTown() {
		return jdbc.queryForObject("""
				select municipality_id from locations.municipality m
				where not exists (select 1 from locations.agency_coverage c where c.municipality_id = m.municipality_id)
				order by random() limit 1""", Integer.class);
	}

	private long id(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	private UUID presentation(long brand, long segment, String name) {
		String key = UUID.randomUUID().toString().substring(0, 8);
		UUID product = jdbc.queryForObject("""
				insert into catalog.product (brand_id, segment_id, commercial_name, slug) values (?, ?, ?, ?)
				returning product_id""", UUID.class, brand, segment, name, "p-" + tag + key);
		UUID presentation = jdbc.queryForObject("""
				insert into catalog.presentation (product_id, reference, short_name, units_per_box)
				values (?, ?, 'PRES X6', 12) returning presentation_id""", UUID.class, product, "R-" + key);
		jdbc.update("insert into catalog.presentation_stock (presentation_id, agency_id, boxes_in_stock) values (?, ?, 20)",
				presentation, agency);
		return presentation;
	}

	private Person shopper() {
		UUID owner = UUID.randomUUID();
		UUID registration = jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name, business_name,
				  phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', ?, 'Comercializadora de Ejemplo', 'Tienda de Ejemplo', '3000000000',
				  'tienda@example.com', 'approved', ?, ?)
				returning business_registration_id""", UUID.class, owner,
				"7" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L) + "-1", UUID.randomUUID(),
				Timestamp.from(clock.instant()));
		UUID branch = jdbc.queryForObject("""
				insert into customers.customer (erp_code, business_name, agency_id) values (?, 'Tienda de Ejemplo', ?)
				returning customer_id""", UUID.class, "C-" + UUID.randomUUID().toString().substring(0, 8), agency);
		jdbc.update("""
				insert into customers.business_registration_branch (business_registration_id, address, municipality_id,
				  customer_id) values (?, 'Calle 1 # 2-3', ?, ?)""", registration, servedTown, branch);
		return new Person(owner, token(owner, "customer"), branch);
	}

	private Person staff(String role, String firstName) {
		UUID id = jdbc.queryForObject("""
				insert into security.app_user (user_status_id, user_type, email)
				values ((select user_status_id from security.user_status where code = 'active'), 'internal', ?)
				returning app_user_id""", UUID.class, "asesor-" + UUID.randomUUID() + "@example.com");
		jdbc.update("insert into security.user_profile (app_user_id, first_name, last_name) values (?, ?, 'Ficticia')",
				id, firstName);
		jdbc.update("insert into security.user_role (app_user_id, role_id) select ?, role_id from security.role where code = ?",
				id, role);
		if ("sales_advisor".equals(role)) {
			jdbc.update("insert into locations.agency_staff (app_user_id, agency_id) values (?, ?)", id, agency);
		}
		return new Person(id, token(id, role), null);
	}

	/** El token se revisa con la hora real, no con el reloj de la prueba. */
	private String token(UUID userId, String role) {
		return "Bearer " + testSessions.issue(userId, List.of(role), Instant.now());
	}

	// ------------------------------------------------------------------ ayudantes

	private MvcTestResult cart(String method, String path, Person who, String body) {
		String etag = mvc.get().uri(CART).header(HttpHeaders.AUTHORIZATION, who.token()).exchange().getResponse()
			.getHeader(HttpHeaders.ETAG);
		var request = mvc.method(HttpMethod.valueOf(method)).uri(CART + path)
			.header(HttpHeaders.AUTHORIZATION, who.token())
			.header(HttpHeaders.IF_MATCH, etag);
		return (body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body)).exchange();
	}

	/** El cliente pide 2 cajas de avena y 1 de jabón. */
	private JsonNode request(Person who) {
		assertThat(cart("PUT", "/items/" + oats, who, "{\"boxes\": 2}")).hasStatusOk();
		assertThat(cart("PUT", "/items/" + soap, who, "{\"boxes\": 1}")).hasStatusOk();
		MvcTestResult sent = cart("POST", "/submit", who, null);
		assertThat(sent).hasStatus(HttpStatus.CREATED);
		return body(sent);
	}

	/** Laura la toma y le pone 45.000 a la avena y 38.000 al jabón: $ 128.000 + IVA $ 24.320 = $ 152.320. */
	private JsonNode priced(Person who) {
		JsonNode quote = request(who);
		MvcTestResult taken = post(laura, QUOTES + "/" + id(quote) + "/take", null);
		assertThat(taken).hasStatusOk();
		JsonNode takenBody = body(taken);
		MvcTestResult priced = mvc.post().uri(QUOTES + "/" + id(quote) + "/price")
			.header(HttpHeaders.AUTHORIZATION, laura.token())
			.header(HttpHeaders.IF_MATCH, taken.getResponse().getHeader(HttpHeaders.ETAG))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"items\": [{\"quoteItemId\": " + itemId(takenBody, "Galletas de avena")
					+ ", \"pricePerBox\": \"45000.00\"}, {\"quoteItemId\": " + itemId(takenBody, "Jabón de barra")
					+ ", \"pricePerBox\": \"38000.00\"}]}")
			.exchange();
		assertThat(priced).hasStatusOk();
		return body(priced);
	}

	private static long itemId(JsonNode quote, String description) {
		return quote.get("items")
			.valueStream()
			.filter(item -> item.get("description").asString().equals(description))
			.findFirst()
			.orElseThrow()
			.get("quoteItemId")
			.asLong();
	}

	private MvcTestResult confirm(Person who, JsonNode quote, String body) {
		return post(who, QUOTES + "/" + id(quote) + "/confirm", body);
	}

	private static String cashAtTheBranch() {
		return "{\"paymentMethod\": \"cash_on_delivery\", \"deliveryType\": \"registered_address\"}";
	}

	private String transferElsewhere(int town) {
		return "{\"paymentMethod\": \"bank_transfer\", \"deliveryType\": \"other_address\", "
				+ "\"deliveryAddress\": \"Carrera 9 # 10-11\", \"deliveryMunicipalityId\": " + town
				+ ", \"deliveryNote\": \"Dejar con el vigilante\"}";
	}

	private MvcTestResult post(Person who, String uri, String body) {
		var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, who.token());
		return (body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body)).exchange();
	}

	private MvcTestResult get(Person who, String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, who.token()).exchange();
	}

	private JsonNode body(MvcTestResult result) {
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private JsonNode read(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return body(result);
	}

	private static String id(JsonNode quote) {
		return quote.get("quoteId").asString();
	}

	private void assertProblem(MvcTestResult result, HttpStatus status, String code) {
		assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
	}

	private int inStock(UUID presentation) {
		return jdbc.queryForObject(
				"select boxes_in_stock from catalog.presentation_stock where presentation_id = ? and agency_id = ?",
				Integer.class, presentation, agency);
	}

	private int reserved(UUID presentation) {
		return jdbc.queryForObject(
				"select coalesce(sum(boxes), 0) from catalog.stock_reservation where presentation_id = ? and agency_id = ?",
				Integer.class, presentation, agency);
	}

	// ------------------------------------------------------------------ confirmar

	@Test
	void confirmingCashOnDeliveryAtTheBranchMakesTheOrderAndSellsTheBoxes() {
		JsonNode quote = priced(customer);

		MvcTestResult confirmed = confirm(customer, quote, cashAtTheBranch());

		assertThat(confirmed).hasStatus(HttpStatus.CREATED);
		JsonNode order = body(confirmed);
		String orderId = order.get("orderId").asString();
		assertThat(confirmed.getResponse().getHeader(HttpHeaders.LOCATION)).endsWith(ORDERS + "/" + orderId);
		assertThat(order.get("orderNumber").asString()).matches("PED-\\d{4}-\\d{6}");
		assertThat(order.get("quoteNumber").asString()).isEqualTo(quote.get("quoteNumber").asString());
		assertThat(order.get("status").asString()).isEqualTo("confirmed");
		assertThat(order.get("customerName").asString()).isEqualTo("Tienda de Ejemplo");
		assertThat(order.get("branch").get("address").asString()).isEqualTo("Calle 1 # 2-3");
		assertThat(order.get("advisorName").asString()).isEqualTo("Laura");
		assertThat(order.get("paymentMethod").asString()).isEqualTo("cash_on_delivery");
		assertThat(order.get("payment").get("state").asString()).isEqualTo("on_delivery");
		assertThat(order.get("deliveryType").asString()).isEqualTo("registered_address");
		assertThat(order.get("deliveryConfirmed").asBoolean()).isTrue();
		assertThat(order.get("subtotalAmount").asString()).isEqualTo("128000.00");
		assertThat(order.get("taxAmount").asString()).isEqualTo("24320.00");
		assertThat(order.get("totalAmount").asString()).isEqualTo("152320.00");
		assertThat(order.get("taxRate").asString()).isEqualTo("19.00");
		assertThat(order.get("items").size()).isEqualTo(2);
		assertThat(order.get("history").get(0).get("status").asString()).isEqualTo("confirmed");

		// Las cajas apartadas pasan a vendidas
		assertThat(inStock(oats)).isEqualTo(18);
		assertThat(inStock(soap)).isEqualTo(19);
		assertThat(reserved(oats)).isZero();
		assertThat(reserved(soap)).isZero();

		JsonNode seen = read(get(customer, QUOTES + "/" + id(quote)));
		assertThat(seen.get("status").asString()).isEqualTo("ordered");
		assertThat(seen.get("orderId").asString()).isEqualTo(orderId);
		assertThat(seen.get("orderNumber").asString()).isEqualTo(order.get("orderNumber").asString());
		JsonNode row = read(get(customer, QUOTES)).get("items").get(0);
		assertThat(row.get("orderNumber").asString()).isEqualTo(order.get("orderNumber").asString());
		assertThat(read(get(customer, ORDERS + "/" + orderId)).get("orderId").asString()).isEqualTo(orderId);
		assertThat(read(get(laura, ORDERS + "/" + orderId)).get("orderId").asString()).isEqualTo(orderId);
		assertThat(read(get(admin, ORDERS + "/" + orderId)).get("orderId").asString()).isEqualTo(orderId);
	}

	@Test
	void anOrderIsNoLongerCancelledAsAQuote() {
		JsonNode quote = priced(customer);
		assertThat(confirm(customer, quote, cashAtTheBranch())).hasStatus(HttpStatus.CREATED);

		assertProblem(post(customer, QUOTES + "/" + id(quote) + "/cancel", null), HttpStatus.CONFLICT, "quote_closed");
		assertThat(inStock(oats)).isEqualTo(18);
	}

	@Test
	void byTransferToAnotherAddressTheOrderWaitsForThePaymentAndTheAdvisor() {
		JsonNode quote = priced(customer);

		JsonNode order = body(confirm(customer, quote, transferElsewhere(servedTown)));

		assertThat(order.get("paymentMethod").asString()).isEqualTo("bank_transfer");
		assertThat(order.get("payment").get("state").asString()).isEqualTo("awaiting");
		assertThat(order.get("payment").get("lastAttemptStatus").isNull()).isTrue();
		assertThat(order.get("deliveryType").asString()).isEqualTo("other_address");
		assertThat(order.get("deliveryAddress").asString()).isEqualTo("Carrera 9 # 10-11");
		assertThat(order.get("deliveryMunicipalityName").isNull()).isFalse();
		assertThat(order.get("deliveryNote").asString()).isEqualTo("Dejar con el vigilante");
		assertThat(order.get("deliveryConfirmed").asBoolean()).isFalse();

		String address = ORDERS + "/" + order.get("orderId").asString() + "/delivery-address/confirm";
		assertThat(post(customer, address, null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(post(pedro, address, null)).hasStatus(HttpStatus.FORBIDDEN);
		JsonNode confirmed = read(post(laura, address, null));
		assertThat(confirmed.get("deliveryConfirmed").asBoolean()).isTrue();
		assertThat(confirmed.get("deliveryConfirmedAt").isNull()).isFalse();
		// Otra vez no cambia nada
		assertThat(read(post(laura, address, null)).get("deliveryConfirmedAt").asString())
			.isEqualTo(confirmed.get("deliveryConfirmedAt").asString());
	}

	@Test
	void anOrderToTheBranchHasNoAddressToConfirm() {
		JsonNode order = body(confirm(customer, priced(customer), cashAtTheBranch()));

		assertProblem(post(laura, ORDERS + "/" + order.get("orderId").asString() + "/delivery-address/confirm", null),
				HttpStatus.CONFLICT, "not_other_address");
	}

	@Test
	void onlyAPricedQuoteOfTheAccountIsConfirmed() {
		JsonNode inReview = request(customer);

		MvcTestResult early = confirm(customer, inReview, cashAtTheBranch());
		assertProblem(early, HttpStatus.CONFLICT, "quote_not_priced");
		assertThat(body(early).get("quoteStatus").asString()).isEqualTo("in_review");

		JsonNode quote = priced(shopper());
		assertThat(confirm(customer, quote, cashAtTheBranch())).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(confirm(laura, quote, cashAtTheBranch())).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void thePaymentAndTheDeliveryAreRequired() {
		JsonNode quote = priced(customer);

		assertThat(confirm(customer, quote, "{\"deliveryType\": \"registered_address\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(confirm(customer, quote, "{\"paymentMethod\": \"cash_on_delivery\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertProblem(confirm(customer, quote,
				"{\"paymentMethod\": \"online\", \"deliveryType\": \"registered_address\"}"),
				HttpStatus.UNPROCESSABLE_CONTENT, "invalid_payment_method");
		assertProblem(confirm(customer, quote,
				"{\"paymentMethod\": \"cash_on_delivery\", \"deliveryType\": \"other_address\", \"deliveryAddress\": \"Carrera 9 # 10-11\"}"),
				HttpStatus.UNPROCESSABLE_CONTENT, "invalid_delivery");
		assertProblem(confirm(customer, quote,
				"{\"paymentMethod\": \"cash_on_delivery\", \"deliveryType\": \"other_address\", \"deliveryMunicipalityId\": "
						+ servedTown + "}"),
				HttpStatus.UNPROCESSABLE_CONTENT, "invalid_delivery");
		assertProblem(confirm(customer, quote, transferElsewhere(otherTown)), HttpStatus.UNPROCESSABLE_CONTENT,
				"invalid_delivery");
		assertThat(inStock(oats)).isEqualTo(20);
		assertThat(reserved(oats)).isEqualTo(2);
	}

	@Test
	void confirmingTwiceGivesOneOrder() throws Exception {
		JsonNode quote = priced(customer);
		Callable<MvcTestResult> click = () -> confirm(customer, quote, cashAtTheBranch());

		List<MvcTestResult> results = atTheSameTime(List.of(click, click));

		assertThat(results.stream().map(r -> r.getResponse().getStatus())).containsExactlyInAnyOrder(201, 409);
		assertThat(inStock(oats)).isEqualTo(18);
		MvcTestResult again = confirm(customer, quote, cashAtTheBranch());
		assertProblem(again, HttpStatus.CONFLICT, "quote_not_priced");
		assertThat(body(again).get("quoteStatus").asString()).isEqualTo("ordered");
		assertThat(body(again).get("orderId").isNull()).isFalse();
	}

	// ------------------------------------------------------------------ ver

	@Test
	void anOrderIsSeenByItsCustomerItsAdvisorAndTheAdmin() {
		JsonNode order = body(confirm(customer, priced(customer), cashAtTheBranch()));
		String uri = ORDERS + "/" + order.get("orderId").asString();

		assertThat(get(shopper(), uri)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(get(pedro, uri)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(customer, ORDERS + "/" + UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void thePaymentMethodsAreCashOnDeliveryAndTransfer() {
		JsonNode methods = read(get(customer, "/api/v1/quotes/payment-methods")).get("items");

		assertThat(methods.valueStream().map(method -> method.get("code").asString()))
			.containsExactly("cash_on_delivery", "bank_transfer");
		assertThat(methods.get(0).get("isOnline").asBoolean()).isFalse();
		assertThat(methods.get(1).get("isOnline").asBoolean()).isTrue();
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
