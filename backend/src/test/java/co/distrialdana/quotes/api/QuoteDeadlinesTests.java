package co.distrialdana.quotes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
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
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.quotes.application.QuoteDeadlines;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-QUO-013 y HU-QUO-015: los plazos en horario laboral (12-ux-ui/quote-deadlines.md). El reloj empieza el lunes 14 de
 * diciembre de 2026 a las 11:20 a. m., el ejemplo de la especificación, con el horario propuesto de la migración. Cada
 * prueba arma su agencia, su catálogo y sus cuentas. Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class QuoteDeadlinesTests {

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

	@Autowired
	private QuoteDeadlines deadlines;

	private String tag;

	private int agency;

	private UUID oats;

	private Person customer;

	private Person laura;

	private Person pedro;

	private Person agencyAdmin;

	private Person otherAdvisor;

	private Person otherAdmin;

	private record Person(UUID userId, String token) {
	}

	@BeforeEach
	void setUp() {
		clock.set(at("2026-12-14T11:20"));
		tag = "qd" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
		agency = newAgency();
		int otherAgency = newAgency();
		Integer line = jdbc.queryForObject("select min(product_line_id) from catalog.product_line", Integer.class);
		long category = id("insert into catalog.category (product_line_id, name) values (?, ?) returning category_id",
				line, "Categoría " + tag);
		long segment = id("insert into catalog.segment (category_id, name) values (?, ?) returning segment_id",
				category, "Segmento " + tag);
		long partner = id("insert into catalog.partner (product_line_id, name) values (?, ?) returning partner_id",
				line, "Aliado " + tag);
		long brand = id("insert into catalog.brand (partner_id, name) values (?, ?) returning brand_id", partner,
				"Marca " + tag);
		oats = presentation(brand, segment);
		customer = shopper();
		laura = staff("sales_advisor", agency, "Laura");
		pedro = staff("sales_advisor", agency, "Pedro");
		agencyAdmin = staff("admin", agency, "Rosa");
		otherAdvisor = staff("sales_advisor", otherAgency, "Sofía");
		otherAdmin = staff("admin", otherAgency, "Marta");
	}

	private static Instant at(String colombianDateTime) {
		return LocalDateTime.parse(colombianDateTime).atZone(COLOMBIA).toInstant();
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

	private UUID presentation(long brand, long segment) {
		String key = UUID.randomUUID().toString().substring(0, 8);
		UUID product = jdbc.queryForObject("""
				insert into catalog.product (brand_id, segment_id, commercial_name, slug) values (?, ?, ?, ?)
				returning product_id""", UUID.class, brand, segment, "Galletas de avena", "p-" + tag + key);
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
		return new Person(owner, token(owner, "customer"));
	}

	private Person staff(String role, Integer agencyId, String firstName) {
		UUID id = jdbc.queryForObject("""
				insert into security.app_user (user_status_id, user_type, email)
				values ((select user_status_id from security.user_status where code = 'active'), 'internal', ?)
				returning app_user_id""", UUID.class, "plazos-" + UUID.randomUUID() + "@example.com");
		jdbc.update("insert into security.user_profile (app_user_id, first_name, last_name) values (?, ?, 'Ficticia')",
				id, firstName);
		jdbc.update("insert into security.user_role (app_user_id, role_id) select ?, role_id from security.role where code = ?",
				id, role);
		if (agencyId != null) {
			jdbc.update("insert into locations.agency_staff (app_user_id, agency_id) values (?, ?)", id, agencyId);
		}
		return new Person(id, token(id, role));
	}

	/** El token se revisa con la hora real, no con el reloj de la prueba. */
	private String token(UUID userId, String role) {
		return "Bearer " + testSessions.issue(userId, List.of(role), Instant.now());
	}

	// ------------------------------------------------------------------ ayudantes

	private MvcTestResult cart(String method, String path, String body) {
		String etag = mvc.get().uri(CART).header(HttpHeaders.AUTHORIZATION, customer.token()).exchange().getResponse()
			.getHeader(HttpHeaders.ETAG);
		var request = mvc.method(org.springframework.http.HttpMethod.valueOf(method)).uri(CART + path)
			.header(HttpHeaders.AUTHORIZATION, customer.token())
			.header(HttpHeaders.IF_MATCH, etag);
		return (body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body)).exchange();
	}

	/** El cliente pide 2 cajas de avena. */
	private String request() {
		assertThat(cart("PUT", "/items/" + oats, "{\"boxes\": 2}")).hasStatusOk();
		MvcTestResult sent = cart("POST", "/submit", null);
		assertThat(sent).hasStatus(HttpStatus.CREATED);
		return body(sent).get("quoteId").asString();
	}

	private JsonNode body(MvcTestResult result) {
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private MvcTestResult post(Person who, String quoteId, String action) {
		return mvc.post().uri(QUOTES + "/" + quoteId + "/" + action).header(HttpHeaders.AUTHORIZATION, who.token())
			.exchange();
	}

	/** Laura la toma y le pone precio. */
	private void price(String quoteId) {
		MvcTestResult taken = post(laura, quoteId, "take");
		assertThat(taken).hasStatusOk();
		long item = body(taken).get("items").get(0).get("quoteItemId").asLong();
		assertThat(mvc.post().uri(QUOTES + "/" + quoteId + "/price").header(HttpHeaders.AUTHORIZATION, laura.token())
			.header(HttpHeaders.IF_MATCH, taken.getResponse().getHeader(HttpHeaders.ETAG))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"items\": [{\"quoteItemId\": " + item + ", \"pricePerBox\": \"10000\"}]}")
			.exchange()).hasStatusOk();
	}

	/** La fila de la lista del cliente. */
	private JsonNode summary(String quoteId) {
		MvcTestResult list = mvc.get().uri(QUOTES).header(HttpHeaders.AUTHORIZATION, customer.token()).exchange();
		assertThat(list).hasStatusOk();
		return body(list).get("items")
			.valueStream()
			.filter(row -> row.get("quoteId").asString().equals(quoteId))
			.findFirst()
			.orElseThrow();
	}

	private Map<String, Object> row(String quoteId) {
		return jdbc.queryForMap("""
				select s.code as status, q.cancel_reason::text as cancel_reason, q.cancelled_by, q.next_reminder_at,
				       q.reminders_sent, q.review_expires_at, q.offer_reminder_at, q.offer_reminder_sent,
				       q.offer_expires_at, q.version
				from quotes.quote q join quotes.quote_status s using (quote_status_id) where q.quote_id = ?::uuid""",
				quoteId);
	}

	private static Instant instant(Map<String, Object> row, String column) {
		Object value = row.get(column);
		return value == null ? null : ((Timestamp) value).toInstant();
	}

	private void runAt(String colombianDateTime) {
		clock.set(at(colombianDateTime));
		deadlines.run();
	}

	private List<String> notices(Person who, String type) {
		return jdbc.queryForList("""
				select n.body from notifications.notification n
				join notifications.notification_type t using (notification_type_id)
				where n.recipient_app_user_id = ? and t.code = ?""", String.class, who.userId(), type);
	}

	private int reserved() {
		return jdbc.queryForObject("""
				select coalesce(sum(boxes), 0) from catalog.stock_reservation
				where presentation_id = ? and agency_id = ? and status = 'in_review'""", Integer.class, oats, agency);
	}

	private int history(String quoteId) {
		return jdbc.queryForObject("select count(*) from quotes.quote_status_history where quote_id = ?::uuid",
				Integer.class, quoteId);
	}

	// ------------------------------------------------------------------ al enviar

	@Test
	void sendingSetsTheAdvisorDeadlinesInBusinessHours() {
		String quote = request();

		Map<String, Object> row = row(quote);
		assertThat(instant(row, "next_reminder_at")).isEqualTo(at("2026-12-14T13:35"));
		assertThat(row.get("reminders_sent")).isEqualTo(0);
		assertThat(instant(row, "review_expires_at")).isEqualTo(at("2026-12-14T15:20"));
		assertThat(Instant.parse(summary(quote).get("reviewExpiresAt").asString())).isEqualTo(at("2026-12-14T15:20"));
		assertThat(summary(quote).get("offerExpiresAt").isNull()).isTrue();
	}

	@Test
	void anAgencyWithItsOwnHoursUsesThem() {
		// Esta agencia abre el lunes de 8:00 a. m. a 6:00 p. m., sin almuerzo
		jdbc.update("""
				insert into quotes.business_hours (agency_id, day_of_week, opens_at, closes_at)
				values (?, 1, '08:00', '18:00')""", agency);

		String quote = request();

		assertThat(instant(row(quote), "next_reminder_at")).isEqualTo(at("2026-12-14T11:35"));
		assertThat(instant(row(quote), "review_expires_at")).isEqualTo(at("2026-12-14T13:20"));
	}

	// ------------------------------------------------------------------ recordatorios al asesor

	@Test
	void theAgencyAdvisorsGetTheFirstReminder() {
		String quote = request();

		runAt("2026-12-14T13:34");
		assertThat(row(quote).get("reminders_sent")).isEqualTo(0);
		runAt("2026-12-14T13:35");

		String expected = "COT-" + number(quote) + " de Tienda de Ejemplo lleva 15 minutos sin atender.";
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(notices(laura, "quote_review_reminder")).containsExactly(expected);
			assertThat(notices(pedro, "quote_review_reminder")).containsExactly(expected);
		});
		assertThat(notices(otherAdvisor, "quote_review_reminder")).isEmpty();
		assertThat(notices(agencyAdmin, "quote_review_reminder")).isEmpty();
		Map<String, Object> row = row(quote);
		assertThat(row.get("reminders_sent")).isEqualTo(1);
		assertThat(instant(row, "next_reminder_at")).isEqualTo(at("2026-12-14T14:20"));
	}

	@Test
	void afterTakingItTheSecondReminderGoesToTheTakerAndTheAgencyAdmins() {
		String quote = request();
		runAt("2026-12-14T13:35");
		assertThat(post(laura, quote, "take")).hasStatusOk();

		runAt("2026-12-14T14:20");

		String expected = "COT-" + number(quote)
				+ " de Tienda de Ejemplo lleva 1 hora sin atender. Se cancela a las 3:20 p. m.";
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(notices(laura, "quote_review_last_reminder")).containsExactly(expected);
			assertThat(notices(agencyAdmin, "quote_review_last_reminder")).containsExactly(expected);
		});
		assertThat(notices(pedro, "quote_review_last_reminder")).isEmpty();
		assertThat(notices(otherAdmin, "quote_review_last_reminder")).isEmpty();
		Map<String, Object> row = row(quote);
		assertThat(row.get("reminders_sent")).isEqualTo(2);
		assertThat(row.get("next_reminder_at")).isNull();
		// Tomarla no detiene el reloj
		assertThat(instant(row, "review_expires_at")).isEqualTo(at("2026-12-14T15:20"));
	}

	// ------------------------------------------------------------------ vencer sin precios

	@Test
	void withoutPricesItIsCancelledAtTwoHoursAndTheBoxesAreFreed() {
		String quote = request();
		assertThat(post(laura, quote, "take")).hasStatusOk();
		long version = (long) (int) row(quote).get("version");
		int historyBefore = history(quote);
		assertThat(reserved()).isEqualTo(2);

		runAt("2026-12-14T15:20");

		Map<String, Object> row = row(quote);
		assertThat(row.get("status")).isEqualTo("cancelled");
		assertThat(row.get("cancel_reason")).isEqualTo("review_expired");
		assertThat(row.get("cancelled_by")).isNull();
		assertThat(row.get("review_expires_at")).isNull();
		assertThat(row.get("next_reminder_at")).isNull();
		assertThat((long) (int) row.get("version")).isGreaterThan(version);
		assertThat(history(quote)).isEqualTo(historyBefore + 1);
		assertThat(reserved()).isZero();
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(notices(customer, "quote_review_expired")).containsExactly("Tu solicitud COT-" + number(quote)
					+ " se canceló porque no alcanzamos a atenderla. Tus cajas quedaron libres.");
			assertThat(notices(laura, "quote_review_expired_advisor"))
				.containsExactly("COT-" + number(quote) + " de Tienda de Ejemplo se canceló: venció sin precios.");
		});
		MvcTestResult detail = mvc.get().uri(QUOTES + "/" + quote).header(HttpHeaders.AUTHORIZATION, customer.token())
			.exchange();
		assertThat(body(detail).get("cancelReason").asString()).isEqualTo("review_expired");
	}

	@Test
	void afterDowntimeItExpiresWithoutSendingStaleReminders() {
		String quote = request();

		runAt("2026-12-14T16:00");

		assertThat(row(quote).get("cancel_reason")).isEqualTo("review_expired");
		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(notices(customer, "quote_review_expired")).hasSize(1));
		assertThat(notices(laura, "quote_review_reminder")).isEmpty();
		assertThat(notices(laura, "quote_review_last_reminder")).isEmpty();
	}

	@Test
	void anExpiredQuoteDoesNotCountAsACustomerCancellation() {
		String quote = request();
		runAt("2026-12-14T15:20");
		assertThat(row(quote).get("status")).isEqualTo("cancelled");

		JsonNode cart = body(mvc.get().uri(CART).header(HttpHeaders.AUTHORIZATION, customer.token()).exchange());
		assertThat(cart.get("cancellationsLeftToday").asInt()).isEqualTo(3);
	}

	// ------------------------------------------------------------------ cotizada: el plazo del cliente

	@Test
	void pricingStopsTheAdvisorDeadlinesAndStartsTheCustomers() {
		String quote = request();
		clock.set(at("2026-12-14T11:30"));

		price(quote);

		Map<String, Object> row = row(quote);
		assertThat(row.get("next_reminder_at")).isNull();
		assertThat(row.get("review_expires_at")).isNull();
		assertThat(instant(row, "offer_reminder_at")).isEqualTo(at("2026-12-14T14:30"));
		assertThat(instant(row, "offer_expires_at")).isEqualTo(at("2026-12-14T15:30"));
		assertThat(Instant.parse(summary(quote).get("offerExpiresAt").asString())).isEqualTo(at("2026-12-14T15:30"));
		assertThat(summary(quote).get("reviewExpiresAt").isNull()).isTrue();
	}

	@Test
	void theCustomerIsRemindedAtOneHourAndItExpiresAtTwo() {
		String quote = request();
		clock.set(at("2026-12-14T11:30"));
		price(quote);

		runAt("2026-12-14T14:30");
		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(notices(customer, "quote_offer_reminder")).containsExactly("Tu cotización COT-"
					+ number(quote) + " vence a las 3:30 p. m. Confírmala para no perder las cajas."));
		assertThat(row(quote).get("offer_reminder_at")).isNull();
		assertThat(row(quote).get("offer_reminder_sent")).isEqualTo(true);

		runAt("2026-12-14T15:30");

		Map<String, Object> row = row(quote);
		assertThat(row.get("status")).isEqualTo("cancelled");
		assertThat(row.get("cancel_reason")).isEqualTo("customer_no_response");
		assertThat(row.get("offer_expires_at")).isNull();
		assertThat(reserved()).isZero();
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(notices(customer, "quote_offer_expired"))
				.containsExactly("Tu cotización COT-" + number(quote) + " venció y tus cajas quedaron libres.");
			assertThat(notices(laura, "quote_offer_expired_advisor"))
				.containsExactly("COT-" + number(quote) + " de Tienda de Ejemplo venció sin respuesta del cliente.");
		});
	}

	@Test
	void aReminderOnAnotherDaySaysTheDay() {
		// Viernes 18 a las 4:30 p. m.: la hora del cliente se cumple el sábado
		clock.set(at("2026-12-18T16:30"));
		String quote = request();
		price(quote);

		runAt("2026-12-19T08:00");

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(notices(customer, "quote_offer_reminder")).containsExactly("Tu cotización COT-"
					+ number(quote) + " vence a las 9:00 a. m. Confírmala para no perder las cajas."));
	}

	@Test
	void cancellingStopsTheDeadlines() {
		String quote = request();
		assertThat(mvc.post().uri(QUOTES + "/" + quote + "/cancel").header(HttpHeaders.AUTHORIZATION, customer.token())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{}")
			.exchange()).hasStatusOk();

		Map<String, Object> row = row(quote);
		assertThat(row.get("next_reminder_at")).isNull();
		assertThat(row.get("review_expires_at")).isNull();

		runAt("2026-12-14T16:00");
		assertThat(row(quote).get("cancel_reason")).isEqualTo("customer_request");
	}

	// ------------------------------------------------------------------ las de antes del despliegue

	@Test
	void openQuotesWithoutDeadlinesGetThemFromNow() {
		String quote = request();
		jdbc.update("update quotes.quote set next_reminder_at = null, review_expires_at = null where quote_id = ?::uuid",
				quote);

		runAt("2026-12-14T14:00");

		Map<String, Object> row = row(quote);
		assertThat(row.get("status")).isEqualTo("in_review");
		assertThat(instant(row, "next_reminder_at")).isEqualTo(at("2026-12-14T14:15"));
		assertThat(instant(row, "review_expires_at")).isEqualTo(at("2026-12-14T16:00"));
	}

	private String number(String quoteId) {
		return jdbc.queryForObject("select substring(quote_number from 5) from quotes.quote where quote_id = ?::uuid",
				String.class, quoteId);
	}

}
