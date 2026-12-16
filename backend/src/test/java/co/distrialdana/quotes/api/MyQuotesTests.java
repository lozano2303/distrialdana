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
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.catalog.application.CartReservations;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-QUO-002, HU-QUO-006 y HU-QUO-007: el cliente envía el carrito, ve en qué va y cancela (12-ux-ui/quote-request.md).
 * Cada prueba arma su catálogo y sus clientes. Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class MyQuotesTests {

	private static final String CART = "/api/v1/quotes/carts/me";

	private static final String QUOTES = "/api/v1/quotes/quotes";

	private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

	private static final int NORTH = 1;

	private static final int SOUTH = 2;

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
	private CartReservations reservations;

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
		// A mediodía en Colombia, para que adelantar el reloj no cambie de día sin querer
		clock.set(Instant.now().atZone(COLOMBIA).with(LocalTime.NOON).toInstant());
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

	/** El token se revisa con la hora real, no con el reloj de la prueba. */
	private String token(UUID userId, String role) {
		return "Bearer " + testSessions.issue(userId, List.of(role), Instant.now());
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

	private MvcTestResult submit(Shopper shopper) {
		return change(HttpMethod.POST, "/submit", shopper, null);
	}

	/** Envía el carrito y devuelve la cotización. */
	private JsonNode request(Shopper shopper) {
		MvcTestResult result = submit(shopper);
		assertThat(result).hasStatus(HttpStatus.CREATED);
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private JsonNode request(Shopper shopper, UUID presentation, int boxes) {
		read(put(shopper, presentation, boxes));
		return request(shopper);
	}

	private MvcTestResult quotes(Shopper shopper, String path) {
		return mvc.get().uri(QUOTES + path).header(HttpHeaders.AUTHORIZATION, shopper.token()).exchange();
	}

	private MvcTestResult cancel(Shopper shopper, JsonNode quote, String body) {
		var request = mvc.post().uri(QUOTES + "/" + id(quote) + "/cancel").header(HttpHeaders.AUTHORIZATION,
				shopper.token());
		return (body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body)).exchange();
	}

	private MvcTestResult returnToCart(Shopper shopper, JsonNode quote) {
		return mvc.post()
			.uri(QUOTES + "/" + id(quote) + "/return-to-cart")
			.header(HttpHeaders.AUTHORIZATION, shopper.token())
			.exchange();
	}

	private String statusOf(JsonNode quote) {
		return jdbc.queryForObject("""
				select s.code from quotes.quote q join quotes.quote_status s using (quote_status_id)
				where q.quote_id = ?::uuid""", String.class, id(quote));
	}

	private static String id(JsonNode quote) {
		return quote.get("quoteId").asString();
	}

	private int quotesOf(Shopper shopper) {
		return jdbc.queryForObject("select count(*) from quotes.quote where requested_by = ?", Integer.class,
				shopper.userId());
	}

	private void setStatus(JsonNode quote, String status) {
		jdbc.update("""
				update quotes.quote set quote_status_id = (select quote_status_id from quotes.quote_status where code = ?)
				where quote_id = ?::uuid""", status, id(quote));
	}

	// ------------------------------------------------------------------ enviar

	@Test
	void sendingTheCartCreatesAQuoteInReviewAndEmptiesIt() {
		put(both, oats, 2);
		assertProblem(submit(both), HttpStatus.CONFLICT, "cart_empty");
		change(HttpMethod.PUT, "/branch", both, "{\"customerId\": \"" + both.branches().getLast() + "\"}");
		put(both, oats, 2);
		put(both, soap, 1);

		MvcTestResult sent = submit(both);

		assertThat(sent).hasStatus(HttpStatus.CREATED);
		JsonNode quote = json.readTree(sent.getResponse().getContentAsByteArray());
		int year = clock.instant().atZone(COLOMBIA).getYear();
		assertThat(quote.get("quoteNumber").asString()).matches("COT-" + year + "-[0-9]{6}");
		assertThat(sent.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(QUOTES + "/" + id(quote));
		assertThat(quote.get("status").asString()).isEqualTo("in_review");
		assertThat(quote.get("totalBoxes").asInt()).isEqualTo(3);
		assertThat(quote.get("branch").get("customerId").asString()).isEqualTo(both.branches().getLast().toString());
		assertThat(quote.get("branch").get("address").asString()).isEqualTo("Calle 1 # 2-" + SOUTH);
		assertThat(quote.get("totalAmount").isNull()).isTrue();
		JsonNode first = quote.get("items").get(0);
		assertThat(first.get("description").asString()).isEqualTo("Galletas de avena");
		assertThat(first.get("unitsPerBox").asInt()).isEqualTo(12);
		assertThat(first.get("boxes").asInt()).isEqualTo(2);
		assertThat(jdbc.queryForObject("select agency_id from quotes.quote where quote_id = ?::uuid", Integer.class,
				id(quote))).isEqualTo(SOUTH);

		JsonNode cart = read(get(both));
		assertThat(cart.get("items").size()).isZero();
		assertThat(cart.get("branch").get("customerId").asString()).isEqualTo(both.branches().getLast().toString());
	}

	@Test
	void theBoxesStayReservedInReviewAndDoNotExpire() {
		request(single, oats, 3);

		clock.advance(Duration.ofHours(3));
		reservations.deleteExpired();

		assertThat(reserved(oats, NORTH)).isEqualTo(3);
		assertThat(jdbc.queryForObject("""
				select count(*) from catalog.stock_reservation
				where presentation_id = ? and status = 'in_review' and quote_id is not null and cart_id is null""",
				Integer.class, oats)).isEqualTo(1);
		assertProblem(put(shopper(NORTH), oats, 8), HttpStatus.CONFLICT, "stock_not_available");
	}

	@Test
	void anExpiredCartIsReservedAgainAndSent() {
		put(single, oats, 4);
		put(single, soap, 2);
		clock.advance(Duration.ofMinutes(6));
		reservations.deleteExpired();

		request(single);

		assertThat(reserved(oats, NORTH)).isEqualTo(4);
		assertThat(reserved(soap, NORTH)).isEqualTo(2);
	}

	@Test
	void ifASingleBoxIsMissingNothingIsSent() {
		put(single, oats, 4);
		put(single, soap, 2);
		clock.advance(Duration.ofMinutes(6));
		put(shopper(NORTH), oats, 7);
		JsonNode before = read(get(single));

		assertProblem(submit(single), HttpStatus.CONFLICT, "cart_not_available");

		assertThat(quotesOf(single)).isZero();
		assertThat(reserved(oats, NORTH)).isEqualTo(7);
		assertThat(reserved(soap, NORTH)).isZero();
		JsonNode after = read(get(single));
		assertThat(item(after, oats).get("boxes").asInt()).isEqualTo(4);
		assertThat(after.get("items")).isEqualTo(before.get("items"));
		assertThat(after.get("cancellationsLeftToday").asInt()).isEqualTo(3);
	}

	/** La reserva, por sí sola, deja por fuera lo agotado y lo que salió del catálogo: no se puede enviar sin decirlo. */
	@Test
	void aProductIsNeverLeftOutSilently() {
		put(single, oats, 2);
		put(single, soap, 2);
		clock.advance(Duration.ofMinutes(6));
		put(shopper(NORTH), oats, 10);
		// El jabón queda apartado y las galletas, agotadas
		read(change(HttpMethod.POST, "/reserve", single, null));
		assertProblem(submit(single), HttpStatus.CONFLICT, "cart_not_available");

		Shopper other = shopper(NORTH);
		UUID rice = presentation("Arroz", 5, 5);
		put(other, rice, 1);
		put(other, soap, 1);
		jdbc.update("update catalog.presentation set is_active = false where presentation_id = ?", rice);
		assertProblem(submit(other), HttpStatus.CONFLICT, "cart_not_available");
		assertThat(quotesOf(single) + quotesOf(other)).isZero();
	}

	@Test
	void anOldTabCannotSend() {
		put(single, oats, 1);
		String old = get(single).getResponse().getHeader(HttpHeaders.ETAG);
		put(single, oats, 2);

		assertProblem(send(HttpMethod.POST, "/submit", single.token(), old, null), HttpStatus.PRECONDITION_FAILED,
				"precondition_failed");
		assertThat(send(HttpMethod.POST, "/submit", single.token(), null, null))
			.hasStatus(HttpStatus.PRECONDITION_REQUIRED);
		assertThat(quotesOf(single)).isZero();
	}

	@Test
	void aBranchThatCannotReserveCannotSend() {
		put(single, oats, 1);
		jdbc.update("update customers.customer set is_active = false, deactivated_at = now() where customer_id = ?", single.branches().getFirst());
		assertProblem(submit(single), HttpStatus.CONFLICT, "branch_cannot_reserve");
	}

	// ------------------------------------------------------------------ límites

	@Test
	void anAccountHasAtMostTwoOpenQuotes() {
		JsonNode first = request(single, oats, 1);
		request(single, oats, 1);
		put(single, oats, 1);

		assertThat(read(get(single)).get("submitBlockedBy").asString()).isEqualTo("open_quotes_limit");
		assertProblem(submit(single), HttpStatus.CONFLICT, "open_quotes_limit");

		// Cotizada sigue abierta; cancelada ya no
		setStatus(first, "priced");
		assertProblem(submit(single), HttpStatus.CONFLICT, "open_quotes_limit");
		assertThat(cancel(single, first, null)).hasStatusOk();
		assertThat(read(get(single)).get("submitBlockedBy").isNull()).isTrue();
		request(single);
	}

	@Test
	void afterThreeCancellationsTheNextOneWaitsUntilTomorrowInColombia() {
		for (int left = 2; left >= 0; left--) {
			assertThat(cancel(single, request(single, oats, 1), null)).hasStatusOk();
			assertThat(read(get(single)).get("cancellationsLeftToday").asInt()).isEqualTo(left);
		}

		// El carrito le sigue funcionando
		read(put(single, oats, 1));
		assertThat(read(get(single)).get("submitBlockedBy").asString()).isEqualTo("daily_cancellations_limit");
		assertProblem(submit(single), HttpStatus.CONFLICT, "daily_cancellations_limit");

		// A las 11:59 p. m. en Colombia ya es otro día en UTC, pero todavía no allá
		clock.set(clock.instant().atZone(COLOMBIA).with(LocalTime.of(23, 59)).toInstant());
		assertProblem(submit(single), HttpStatus.CONFLICT, "daily_cancellations_limit");
		clock.advance(Duration.ofMinutes(2));
		assertThat(read(get(single)).get("cancellationsLeftToday").asInt()).isEqualTo(3);
		request(single);
	}

	@Test
	void onlyWhatTheCustomerCancelledCounts() {
		for (int i = 0; i < 3; i++) {
			JsonNode quote = request(single, oats, 1);
			setStatus(quote, "cancelled");
			jdbc.update("""
					update quotes.quote set cancel_reason = 'review_expired', cancelled_at = ? where quote_id = ?::uuid""",
					Timestamp.from(clock.instant()), id(quote));
		}
		assertThat(read(get(single)).get("cancellationsLeftToday").asInt()).isEqualTo(3);
		request(single, oats, 1);
	}

	@Test
	void theCapCountsTheCartAndTheOpenQuotesTogether() {
		UUID plenty = presentation("Arroz", 500, 0);
		JsonNode quote = request(single, plenty, 30);

		MvcTestResult tooMany = put(single, plenty, 21);
		assertProblem(tooMany, HttpStatus.UNPROCESSABLE_CONTENT, "box_limit_exceeded");
		assertThat(tooMany).bodyJson().extractingPath("$.maxBoxes").isEqualTo(50);
		assertThat(tooMany).bodyJson().extractingPath("$.boxesInQuotes").isEqualTo(30);
		assertThat(tooMany).bodyJson().extractingPath("$.detail").asString().contains("Te quedan 20");
		assertThat(item(read(put(single, plenty, 20)), plenty).get("maxBoxes").asInt()).isEqualTo(20);

		// Al cancelar, vuelve a tener el tope completo
		assertThat(cancel(single, quote, null)).hasStatusOk();
		assertThat(item(read(put(single, plenty, 50)), plenty).get("maxBoxes").asInt()).isEqualTo(50);
	}

	// ------------------------------------------------------------------ ver

	@Test
	void myQuotesAreListedNewestFirstWithTheirBranch() {
		JsonNode older = request(single, oats, 1);
		clock.advance(Duration.ofMinutes(1));
		JsonNode newer = request(single, soap, 2);

		JsonNode page = read(quotes(single, ""));
		assertThat(page.get("items").valueStream().map(MyQuotesTests::id)).containsExactly(id(newer), id(older));
		assertThat(page.get("items").get(0).get("totalBoxes").asInt()).isEqualTo(2);
		assertThat(page.get("items").get(0).get("branch").get("address").asString()).isEqualTo("Calle 1 # 2-1");
		assertThat(page.get("page").get("totalElements").asInt()).isEqualTo(2);

		assertThat(cancel(single, older, null)).hasStatusOk();
		assertThat(read(quotes(single, "?status=cancelled")).get("items").valueStream().map(MyQuotesTests::id))
			.containsExactly(id(older));
		assertThat(read(quotes(single, "?page=1&size=1")).get("items").valueStream().map(MyQuotesTests::id))
			.containsExactly(id(older));
		assertThat(quotes(single, "?size=101")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(quotes(single, "?status=otra")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void theQuoteKeepsWhatWasAskedForEvenIfTheCatalogChanges() {
		JsonNode quote = request(single, oats, 2);
		jdbc.update("update catalog.product set commercial_name = 'Otro nombre' where product_id = "
				+ "(select product_id from catalog.presentation where presentation_id = ?)", oats);
		jdbc.update("update catalog.presentation set units_per_box = 24 where presentation_id = ?", oats);
		jdbc.update("update customers.business_registration set status = 'revoked' where app_user_id = ?",
				single.userId());

		JsonNode seen = read(quotes(single, "/" + id(quote)));

		assertThat(seen.get("items").get(0).get("description").asString()).isEqualTo("Galletas de avena");
		assertThat(seen.get("items").get(0).get("unitsPerBox").asInt()).isEqualTo(12);
		assertThat(seen.get("branch").get("address").asString()).isEqualTo("Calle 1 # 2-1");
	}

	@Test
	void nobodySeesOrCancelsTheQuoteOfAnother() {
		JsonNode quote = request(single, oats, 1);

		assertThat(quotes(both, "/" + id(quote))).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(cancel(both, quote, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(read(quotes(both, "")).get("items").size()).isZero();
		assertThat(quotes(single, "/" + UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri(QUOTES)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(mvc.get().uri(QUOTES).header(HttpHeaders.AUTHORIZATION, token(UUID.randomUUID(), "sales_advisor")))
			.hasStatus(HttpStatus.BAD_REQUEST); // el personal escoge la lista con view (HU-QUO-003)
		assertThat(reserved(oats, NORTH)).isEqualTo(1);
	}

	// ------------------------------------------------------------------ cancelar

	@Test
	void cancellingFreesTheBoxesAndIsFinal() {
		JsonNode quote = request(single, oats, 3);

		JsonNode cancelled = read(cancel(single, quote, "{\"motive\": \"wrong_order\"}"));

		assertThat(cancelled.get("status").asString()).isEqualTo("cancelled");
		assertThat(cancelled.get("cancelReason").asString()).isEqualTo("customer_request");
		assertThat(cancelled.get("cancelledAt").isNull()).isFalse();
		assertThat(reserved(oats, NORTH)).isZero();
		assertThat(jdbc.queryForObject("""
				select customer_cancel_motive::text from quotes.quote where quote_id = ?::uuid and cancelled_by = ?""",
				String.class, id(quote), single.userId())).isEqualTo("wrong_order");
		assertThat(jdbc.queryForList("""
				select s.code from quotes.quote_status_history h join quotes.quote_status s using (quote_status_id)
				where h.quote_id = ?::uuid order by h.quote_status_history_id""", String.class, id(quote)))
			.containsExactly("in_review", "cancelled");

		MvcTestResult again = cancel(single, quote, null);
		assertProblem(again, HttpStatus.CONFLICT, "quote_closed");
		assertThat(again).bodyJson().extractingPath("$.quoteStatus").isEqualTo("cancelled");
		// Sin sanción: puede armar otro de una vez
		request(single, oats, 3);
	}

	@Test
	void anOrderCannotBeCancelledAsAQuoteAndTheMotiveIsOneOfTheList() {
		JsonNode quote = request(single, oats, 1);
		assertThat(cancel(single, quote, "{\"motive\": \"porque sí\"}")).hasStatus(HttpStatus.BAD_REQUEST);
		setStatus(quote, "ordered");
		MvcTestResult rejected = cancel(single, quote, "{}");
		assertProblem(rejected, HttpStatus.CONFLICT, "quote_closed");
		assertThat(rejected).bodyJson().extractingPath("$.quoteStatus").isEqualTo("ordered");
		assertThat(reserved(oats, NORTH)).isEqualTo(1);
	}

	// ------------------------------------------------------------------ ajustar (HU-QUO-005)

	@Test
	void adjustingPutsTheQuoteBackInTheCartWithItsBoxesStillHeld() {
		change(HttpMethod.PUT, "/branch", both, "{\"customerId\": \"" + both.branches().getLast() + "\"}");
		put(both, oats, 2);
		put(both, soap, 1);
		JsonNode quote = request(both);
		clock.advance(Duration.ofHours(1));

		MvcTestResult returned = returnToCart(both, quote);

		JsonNode cart = read(returned);
		assertThat(returned.getResponse().getHeader(HttpHeaders.ETAG))
			.isEqualTo(get(both).getResponse().getHeader(HttpHeaders.ETAG));
		assertThat(cart.get("branch").get("customerId").asString()).isEqualTo(both.branches().getLast().toString());
		assertThat(item(cart, oats).get("boxes").asInt()).isEqualTo(2);
		assertThat(item(cart, oats).get("status").asString()).isEqualTo("reserved");
		assertThat(item(cart, soap).get("boxes").asInt()).isEqualTo(1);
		assertThat(cart.get("totalBoxes").asInt()).isEqualTo(3);
		assertThat(Instant.parse(cart.get("reservationExpiresAt").asString()))
			.isEqualTo(clock.instant().plus(Duration.ofMinutes(5)).truncatedTo(java.time.temporal.ChronoUnit.MICROS));
		// Las cajas nunca se soltaron: pasaron del estado en revisión al carrito
		assertThat(reserved(oats, SOUTH)).isEqualTo(2);
		assertThat(jdbc.queryForObject("""
				select count(*) from catalog.stock_reservation
				where quote_id is null and status = 'in_cart' and cart_id is not null and presentation_id in (?, ?)""",
				Integer.class, oats, soap)).isEqualTo(2);

		JsonNode seen = read(quotes(both, "/" + id(quote)));
		assertThat(seen.get("status").asString()).isEqualTo("returned_to_cart");
		assertThat(Instant.parse(seen.get("returnedAt").asString())).isEqualTo(clock.instant());
		assertThat(seen.get("cancelReason").isNull()).isTrue();
		assertThat(seen.get("reviewExpiresAt").isNull()).isTrue();
		assertThat(jdbc.queryForObject("""
				select count(*) from quotes.quote where quote_id = ?::uuid and next_reminder_at is null
				  and review_expires_at is null and offer_reminder_at is null and offer_expires_at is null""",
				Integer.class, id(quote))).isEqualTo(1);
		assertThat(jdbc.queryForList("""
				select s.code from quotes.quote_status_history h join quotes.quote_status s using (quote_status_id)
				where h.quote_id = ?::uuid and h.changed_by = ? order by h.quote_status_history_id""", String.class,
				id(quote), both.userId()))
			.containsExactly("in_review", "returned_to_cart");

		// Desde ahí es un carrito como cualquiera: cambia las cajas y la envía de nuevo, con otro número
		read(put(both, oats, 1));
		JsonNode again = request(both);
		assertThat(again.get("quoteNumber").asString()).isNotEqualTo(quote.get("quoteNumber").asString());
		assertThat(reserved(oats, SOUTH)).isEqualTo(1);
	}

	@Test
	void aPricedQuoteCanBeAdjustedAndItCountsNeitherAsACancellationNorAsOpen() {
		JsonNode quote = request(single, oats, 1);
		request(single, soap, 1);
		setStatus(quote, "priced");

		read(returnToCart(single, quote));

		JsonNode cart = read(get(single));
		assertThat(cart.get("cancellationsLeftToday").asInt()).isEqualTo(3);
		assertThat(cart.get("submitBlockedBy").isNull()).isTrue();
		assertThat(statusOf(quote)).isEqualTo("returned_to_cart");
		request(single);
	}

	@Test
	void onlyAnOpenQuoteOfMineCanBeAdjusted() {
		JsonNode quote = request(single, oats, 1);
		assertThat(returnToCart(both, quote)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.post().uri(QUOTES + "/" + id(quote) + "/return-to-cart")).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(mvc.post()
			.uri(QUOTES + "/" + id(quote) + "/return-to-cart")
			.header(HttpHeaders.AUTHORIZATION, token(UUID.randomUUID(), "sales_advisor"))).hasStatus(HttpStatus.FORBIDDEN);

		for (String status : List.of("ordered", "cancelled", "returned_to_cart")) {
			setStatus(quote, status);
			MvcTestResult rejected = returnToCart(single, quote);
			assertProblem(rejected, HttpStatus.CONFLICT, "quote_closed");
			assertThat(rejected).bodyJson().extractingPath("$.quoteStatus").isEqualTo(status);
		}
		assertThat(read(get(single)).get("items").size()).isZero();
		assertThat(reserved(oats, NORTH)).isEqualTo(1);
	}

	@Test
	void onlyAnEmptyCartTakesTheQuoteBack() {
		JsonNode quote = request(single, oats, 1);
		read(put(single, soap, 2));

		assertProblem(returnToCart(single, quote), HttpStatus.CONFLICT, "cart_not_empty");

		assertThat(statusOf(quote)).isEqualTo("in_review");
		JsonNode cart = read(get(single));
		assertThat(cart.get("items").size()).isEqualTo(1);
		assertThat(item(cart, soap).get("boxes").asInt()).isEqualTo(2);
		assertThat(reserved(oats, NORTH)).isEqualTo(1);
	}

	@Test
	void aBranchThatCannotReserveCannotTakeTheQuoteBack() {
		JsonNode quote = request(single, oats, 1);
		jdbc.update("update customers.customer set is_active = false, deactivated_at = now() where customer_id = ?",
				single.branches().getFirst());

		assertProblem(returnToCart(single, quote), HttpStatus.CONFLICT, "branch_cannot_reserve");

		assertThat(statusOf(quote)).isEqualTo("in_review");
		assertThat(reserved(oats, NORTH)).isEqualTo(1);
		// Puede cancelarla
		assertThat(cancel(single, quote, null)).hasStatusOk();
	}

	@Test
	void aProductThatLeftTheCatalogComesBackUnavailable() {
		put(single, oats, 1);
		JsonNode quote = request(single, soap, 2);
		jdbc.update("update catalog.presentation set is_active = false where presentation_id = ?", soap);

		JsonNode cart = read(returnToCart(single, quote));

		assertThat(item(cart, soap).get("status").asString()).isEqualTo("unavailable");
		assertThat(item(cart, oats).get("status").asString()).isEqualTo("reserved");
		assertProblem(submit(single), HttpStatus.CONFLICT, "cart_not_available");
	}

	// ------------------------------------------------------------------ a la vez

	@Test
	void twoClicksSendOnlyOneQuote() throws Exception {
		put(single, oats, 2);
		String etag = get(single).getResponse().getHeader(HttpHeaders.ETAG);
		Callable<MvcTestResult> click = () -> send(HttpMethod.POST, "/submit", single.token(), etag, null);

		assertThat(atTheSameTime(List.of(click, click)).stream().map(r -> r.getResponse().getStatus()))
			.containsExactlyInAnyOrder(201, 412);
		assertThat(quotesOf(single)).isEqualTo(1);
		assertThat(reserved(oats, NORTH)).isEqualTo(2);
	}

	@Test
	void theLastBoxGoesToOnlyOneOfTheTwoWhoSendWithTheReservationExpired() throws Exception {
		Shopper other = shopper(NORTH);
		put(single, oats, 10);
		clock.advance(Duration.ofMinutes(6));
		put(other, oats, 10);
		clock.advance(Duration.ofMinutes(6));

		List<MvcTestResult> results = atTheSameTime(List.of(() -> submit(single), () -> submit(other)));

		assertThat(results.stream().map(r -> r.getResponse().getStatus())).containsExactlyInAnyOrder(201, 409);
		assertThat(reserved(oats, NORTH)).isEqualTo(10);
	}

	@Test
	void cancellingTwiceAtOnceFreesTheBoxesOnce() throws Exception {
		JsonNode quote = request(single, oats, 2);
		Callable<MvcTestResult> click = () -> cancel(single, quote, null);

		assertThat(atTheSameTime(List.of(click, click)).stream().map(r -> r.getResponse().getStatus()))
			.containsExactlyInAnyOrder(200, 409);
		assertThat(read(get(single)).get("cancellationsLeftToday").asInt()).isEqualTo(2);
		assertThat(reserved(oats, NORTH)).isZero();
	}

	@Test
	void adjustingTwiceAtOnceFillsTheCartOnce() throws Exception {
		JsonNode quote = request(single, oats, 2);
		Callable<MvcTestResult> click = () -> returnToCart(single, quote);

		assertThat(atTheSameTime(List.of(click, click)).stream().map(r -> r.getResponse().getStatus()))
			.containsExactlyInAnyOrder(200, 409);
		assertThat(item(read(get(single)), oats).get("boxes").asInt()).isEqualTo(2);
		assertThat(reserved(oats, NORTH)).isEqualTo(2);
	}

	@Test
	void adjustingAndCancellingAtOnceDoOnlyOne() throws Exception {
		JsonNode quote = request(single, oats, 2);

		List<MvcTestResult> results = atTheSameTime(
				List.of(() -> returnToCart(single, quote), () -> cancel(single, quote, null)));

		assertThat(results.stream().map(r -> r.getResponse().getStatus())).containsExactlyInAnyOrder(200, 409);
		boolean adjusted = statusOf(quote).equals("returned_to_cart");
		assertThat(read(get(single)).get("items").size()).isEqualTo(adjusted ? 1 : 0);
		assertThat(reserved(oats, NORTH)).isEqualTo(adjusted ? 2 : 0);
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
