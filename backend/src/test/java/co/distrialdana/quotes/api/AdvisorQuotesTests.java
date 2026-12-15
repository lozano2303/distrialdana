package co.distrialdana.quotes.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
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
 * HU-QUO-003: el asesor toma la solicitud, le pone precios y el cliente los ve (12-ux-ui/quote-pricing.md). Cada prueba
 * arma su agencia, su catálogo, sus clientes y sus asesores. Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class AdvisorQuotesTests {

	private static final String CART = "/api/v1/quotes/carts/me";

	private static final String QUOTES = "/api/v1/quotes/quotes";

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

	private int otherAgency;

	private UUID oats;

	private UUID soap;

	private Person customer;

	private Person laura;

	private Person pedro;

	private Person fromOtherAgency;

	private Person headquarters;

	private Person admin;

	/** Una cuenta con su token. {@code branch} solo en los clientes. */
	private record Person(UUID userId, String token, UUID branch) {
	}

	@BeforeEach
	void setUp() {
		clock.set(Instant.now().atZone(COLOMBIA).with(LocalTime.NOON).toInstant());
		tag = "qp" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
		agency = newAgency();
		otherAgency = newAgency();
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
		laura = staff("sales_advisor", agency, "Laura");
		pedro = staff("sales_advisor", agency, "Pedro");
		fromOtherAgency = staff("sales_advisor", otherAgency, "Sofía");
		headquarters = staff("sales_advisor", null, "Andrés");
		admin = staff("admin", null, "Marta");
	}

	private long id(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	private int newAgency() {
		return jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id)
				values (?, (select min(municipality_id) from locations.municipality)) returning agency_id""", Integer.class,
				"Agencia Ficticia " + UUID.randomUUID());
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
				  customer_id) values (?, 'Calle 1 # 2-3', (select min(municipality_id) from locations.municipality), ?)""",
				registration, branch);
		return new Person(owner, token(owner, "customer"), branch);
	}

	private Person staff(String role, Integer agencyId, String firstName) {
		UUID id = jdbc.queryForObject("""
				insert into security.app_user (user_status_id, user_type, email)
				values ((select user_status_id from security.user_status where code = 'active'), 'internal', ?)
				returning app_user_id""", UUID.class, "asesor-" + UUID.randomUUID() + "@example.com");
		jdbc.update("insert into security.user_profile (app_user_id, first_name, last_name) values (?, ?, 'Ficticia')",
				id, firstName);
		jdbc.update("insert into security.user_role (app_user_id, role_id) select ?, role_id from security.role where code = ?",
				id, role);
		if (agencyId != null) {
			jdbc.update("insert into locations.agency_staff (app_user_id, agency_id) values (?, ?)", id, agencyId);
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
		var request = mvc.method(org.springframework.http.HttpMethod.valueOf(method)).uri(CART + path)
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

	private JsonNode body(MvcTestResult result) {
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private JsonNode read(MvcTestResult result) {
		assertThat(result).hasStatusOk();
		return body(result);
	}

	private MvcTestResult get(Person who, String path) {
		return mvc.get().uri(QUOTES + path).header(HttpHeaders.AUTHORIZATION, who.token()).exchange();
	}

	private MvcTestResult post(Person who, JsonNode quote, String action) {
		return mvc.post().uri(QUOTES + "/" + id(quote) + "/" + action).header(HttpHeaders.AUTHORIZATION, who.token())
			.exchange();
	}

	private MvcTestResult price(Person who, JsonNode quote, String etag, String body) {
		var request = mvc.post().uri(QUOTES + "/" + id(quote) + "/price").header(HttpHeaders.AUTHORIZATION, who.token())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body);
		return (etag == null ? request : request.header(HttpHeaders.IF_MATCH, etag)).exchange();
	}

	/** Los precios de avena y jabón, en ese orden. */
	private String prices(JsonNode quote, String oatsPrice, String soapPrice) {
		return "{\"items\": [{\"quoteItemId\": " + itemId(quote, "Galletas de avena") + ", \"pricePerBox\": \""
				+ oatsPrice + "\"}, {\"quoteItemId\": " + itemId(quote, "Jabón de barra") + ", \"pricePerBox\": \""
				+ soapPrice + "\"}]}";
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

	/** Toma la cotización y devuelve su ETag. */
	private String take(Person advisor, JsonNode quote) {
		MvcTestResult taken = post(advisor, quote, "take");
		assertThat(taken).hasStatusOk();
		return taken.getResponse().getHeader(HttpHeaders.ETAG);
	}

	private List<String> ids(MvcTestResult list) {
		return read(list).get("items").valueStream().map(item -> item.get("quoteId").asString()).toList();
	}

	private static String id(JsonNode quote) {
		return quote.get("quoteId").asString();
	}

	private void assertProblem(MvcTestResult result, HttpStatus status, String code) {
		assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
	}

	private int reserved(UUID presentation) {
		return jdbc.queryForObject("""
				select coalesce(sum(boxes), 0) from catalog.stock_reservation
				where presentation_id = ? and agency_id = ? and (status = 'in_review' or expires_at > ?)""",
				Integer.class, presentation, agency, Timestamp.from(clock.instant()));
	}

	private String status(JsonNode quote) {
		return jdbc.queryForObject("""
				select s.code from quotes.quote q join quotes.quote_status s using (quote_status_id)
				where q.quote_id = ?::uuid""", String.class, id(quote));
	}

	// ------------------------------------------------------------------ pendientes

	@Test
	void theAdvisorsOfTheAgencySeeTheNewRequestsOldestFirst() {
		JsonNode first = request(customer);
		clock.advance(Duration.ofMinutes(1));
		JsonNode second = request(shopper());

		assertThat(ids(get(laura, "?view=pending"))).containsExactly(id(first), id(second));
		JsonNode row = read(get(laura, "?view=pending")).get("items").get(0);
		assertThat(row.get("customerName").asString()).isEqualTo("Tienda de Ejemplo");
		assertThat(row.get("totalBoxes").asInt()).isEqualTo(3);
		assertThat(row.get("totalItems").asInt()).isEqualTo(2);
		assertThat(row.get("agencyId").asInt()).isEqualTo(agency);
		assertThat(row.get("branch").get("address").asString()).isEqualTo("Calle 1 # 2-3");
		assertThat(ids(get(fromOtherAgency, "?view=pending"))).isEmpty();
		assertThat(read(get(laura, "/" + id(first))).get("items").size()).isEqualTo(2);
	}

	@Test
	void theListsAreForTheStaffAndTheyChooseWhich() {
		request(customer);

		assertProblem(get(laura, ""), HttpStatus.BAD_REQUEST, "view_required");
		assertThat(get(customer, "?view=pending")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(admin, "?view=mine")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(admin, "?view=pending")).hasStatusOk();
	}

	// ------------------------------------------------------------------ tomar

	@Test
	void takingLeavesItWithTheAdvisorAndOutOfThePendingOfTheOthers() {
		JsonNode quote = request(customer);

		JsonNode taken = read(post(laura, quote, "take"));

		assertThat(taken.get("advisorName").asString()).isEqualTo("Laura");
		assertThat(taken.get("takenAt").isNull()).isFalse();
		assertThat(taken.get("status").asString()).isEqualTo("in_review");
		// Para que la web calcule mientras el asesor escribe
		assertThat(taken.get("taxRate").asString()).isEqualTo("19.00");
		assertThat(taken.get("totalAmount").isNull()).isTrue();
		assertThat(ids(get(pedro, "?view=pending"))).doesNotContain(id(quote));
		assertThat(ids(get(laura, "?view=mine"))).contains(id(quote));
		assertThat(post(laura, quote, "take")).hasStatusOk();
		MvcTestResult late = post(pedro, quote, "take");
		assertProblem(late, HttpStatus.CONFLICT, "quote_already_taken");
		assertThat(body(late).get("advisorName").asString()).isEqualTo("Laura");
		JsonNode seen = read(get(customer, "/" + id(quote)));
		assertThat(seen.get("advisorName").asString()).isEqualTo("Laura");
		assertThat(seen.get("totalAmount").isNull()).isTrue();
	}

	@Test
	void onlyTheAdvisorsOfItsAgencyOrWithoutAgencyTakeIt() {
		JsonNode quote = request(customer);

		assertThat(post(fromOtherAgency, quote, "take")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(fromOtherAgency, "/" + id(quote))).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(post(admin, quote, "take")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(post(customer, quote, "take")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(read(get(admin, "/" + id(quote))).get("quoteId").asString()).isEqualTo(id(quote));
		assertThat(read(post(headquarters, quote, "take")).get("advisorName").asString()).isEqualTo("Andrés");
	}

	@Test
	void twoAdvisorsTakingAtOnceLeaveOnlyOne() throws Exception {
		JsonNode quote = request(customer);

		List<MvcTestResult> results = atTheSameTime(
				List.of(() -> post(laura, quote, "take"), () -> post(pedro, quote, "take")));

		assertThat(results.stream().map(r -> r.getResponse().getStatus())).containsExactlyInAnyOrder(200, 409);
	}

	@Test
	void aCancelledRequestCannotBeTaken() {
		JsonNode quote = request(customer);
		assertThat(post(customer, quote, "cancel")).hasStatusOk();

		MvcTestResult taken = post(laura, quote, "take");

		assertProblem(taken, HttpStatus.CONFLICT, "quote_closed");
		assertThat(body(taken).get("quoteStatus").asString()).isEqualTo("cancelled");
		assertThat(ids(get(laura, "?view=pending"))).doesNotContain(id(quote));
	}

	// ------------------------------------------------------------------ devolver a pendientes

	@Test
	void releasingPutsItBackInPendingUntilItHasPrices() {
		JsonNode quote = request(customer);
		take(laura, quote);

		assertThat(post(pedro, quote, "release")).hasStatus(HttpStatus.FORBIDDEN);
		JsonNode released = read(post(laura, quote, "release"));

		assertThat(released.get("advisorName").isNull()).isTrue();
		assertThat(released.get("takenAt").isNull()).isTrue();
		assertThat(ids(get(pedro, "?view=pending"))).contains(id(quote));
		assertThat(jdbc.queryForObject("""
				select count(*) from quotes.quote_status_history where quote_id = ?::uuid and changed_by = ?
				and note = 'Devuelta a pendientes'""", Integer.class, id(quote), laura.userId())).isEqualTo(1);

		String etag = take(pedro, quote);
		assertThat(price(pedro, quote, etag, prices(quote, "45000", "38000"))).hasStatusOk();
		assertProblem(post(pedro, quote, "release"), HttpStatus.CONFLICT, "quote_not_in_review");
	}

	// ------------------------------------------------------------------ poner precios

	@Test
	void pricingLeavesItPricedWithItsTotals() {
		JsonNode quote = request(customer);
		String etag = take(laura, quote);

		MvcTestResult result = price(laura, quote, etag, prices(quote, "45000.00", "38000"));

		JsonNode priced = read(result);
		assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).isNotEqualTo(etag);
		assertThat(priced.get("status").asString()).isEqualTo("priced");
		assertThat(priced.get("subtotalAmount").asString()).isEqualTo("128000.00");
		assertThat(priced.get("taxAmount").asString()).isEqualTo("24320.00");
		assertThat(priced.get("totalAmount").asString()).isEqualTo("152320.00");
		assertThat(priced.get("taxRate").asString()).isEqualTo("19.00");
		assertThat(priced.get("pricedAt").isNull()).isFalse();
		JsonNode oatsLine = priced.get("items").valueStream()
			.filter(item -> item.get("description").asString().equals("Galletas de avena"))
			.findFirst()
			.orElseThrow();
		assertThat(oatsLine.get("pricePerBox").asString()).isEqualTo("45000.00");
		assertThat(oatsLine.get("lineTotal").asString()).isEqualTo("90000.00");

		JsonNode mine = read(get(customer, "")).get("items").get(0);
		assertThat(mine.get("status").asString()).isEqualTo("priced");
		assertThat(mine.get("totalAmount").asString()).isEqualTo("152320.00");
		assertThat(read(get(customer, "/" + id(quote))).get("taxRate").asString()).isEqualTo("19.00");
		assertThat(jdbc.queryForObject("select tax_rate from quotes.quote where quote_id = ?::uuid", String.class,
				id(quote))).isEqualTo("19.00");
		assertThat(reserved(oats)).isEqualTo(2);
		assertProblem(price(laura, quote, result.getResponse().getHeader(HttpHeaders.ETAG),
				prices(quote, "1", "1")), HttpStatus.CONFLICT, "quote_not_in_review");
	}

	@Test
	void thePricesAreCheckedBeforeSavingAnything() {
		JsonNode quote = request(customer);
		String etag = take(laura, quote);

		MvcTestResult missing = price(laura, quote, etag, "{\"items\": [{\"quoteItemId\": "
				+ itemId(quote, "Galletas de avena") + ", \"pricePerBox\": \"45000.00\"}]}");
		assertProblem(missing, HttpStatus.UNPROCESSABLE_CONTENT, "invalid_prices");
		assertThat(body(missing).get("detail").asString()).isEqualTo("Falta el precio de Jabón de barra.");
		assertProblem(price(laura, quote, etag, prices(quote, "45000.50", "1")), HttpStatus.UNPROCESSABLE_CONTENT,
				"invalid_prices");
		assertProblem(price(laura, quote, etag, prices(quote, "0", "1")), HttpStatus.UNPROCESSABLE_CONTENT,
				"invalid_prices");
		assertThat(price(laura, quote, "\"999\"", prices(quote, "1", "1"))).hasStatus(HttpStatus.PRECONDITION_FAILED);
		assertThat(price(laura, quote, null, prices(quote, "1", "1"))).hasStatus(HttpStatus.PRECONDITION_REQUIRED);

		assertThat(status(quote)).isEqualTo("in_review");
		assertThat(jdbc.queryForObject("select count(*) from quotes.quote_item where quote_id = ?::uuid and price_per_box is not null",
				Integer.class, id(quote))).isZero();
	}

	@Test
	void onlyTheAdvisorWhoTookItSetsThePrices() {
		JsonNode quote = request(customer);
		String untaken = read(get(laura, "/" + id(quote))).get("quoteId").asString();
		assertThat(untaken).isEqualTo(id(quote));
		String etag = get(laura, "/" + id(quote)).getResponse().getHeader(HttpHeaders.ETAG);

		assertProblem(price(laura, quote, etag, prices(quote, "1", "1")), HttpStatus.FORBIDDEN, "quote_not_yours");
		etag = take(laura, quote);
		assertProblem(price(pedro, quote, etag, prices(quote, "1", "1")), HttpStatus.FORBIDDEN, "quote_not_yours");
		assertThat(price(admin, quote, etag, prices(quote, "1", "1"))).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void ifTheCustomerCancelsWhileTheAdvisorWritesTheAdvisorIsTold() {
		JsonNode quote = request(customer);
		String etag = take(laura, quote);
		assertThat(post(customer, quote, "cancel")).hasStatusOk();

		MvcTestResult late = price(laura, quote, etag, prices(quote, "45000", "38000"));

		assertProblem(late, HttpStatus.CONFLICT, "quote_closed");
		assertThat(body(late).get("quoteStatus").asString()).isEqualTo("cancelled");
		assertThat(reserved(oats)).isZero();
	}

	@Test
	void theCustomerCancelsAPricedQuoteAndTheBoxesAreFreed() {
		JsonNode quote = request(customer);
		String etag = take(laura, quote);
		assertThat(price(laura, quote, etag, prices(quote, "45000", "38000"))).hasStatusOk();

		JsonNode cancelled = read(post(customer, quote, "cancel"));

		assertThat(cancelled.get("status").asString()).isEqualTo("cancelled");
		assertThat(cancelled.get("totalAmount").asString()).isEqualTo("152320.00");
		assertThat(reserved(oats)).isZero();
		assertThat(reserved(soap)).isZero();
	}

	@Test
	void cancellingAndPricingAtOnceGoOneAfterTheOther() throws Exception {
		JsonNode quote = request(customer);
		String etag = take(laura, quote);

		List<MvcTestResult> results = atTheSameTime(List.of(() -> post(customer, quote, "cancel"),
				() -> price(laura, quote, etag, prices(quote, "45000", "38000"))));

		// Si el precio llega primero, el cliente cancela la cotizada; si no, el asesor recibe quote_closed
		assertThat(results.getFirst()).hasStatusOk();
		assertThat(results.getLast().getResponse().getStatus()).isIn(200, 409);
		assertThat(status(quote)).isEqualTo("cancelled");
		assertThat(reserved(oats)).isZero();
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
