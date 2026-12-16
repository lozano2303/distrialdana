package co.distrialdana.quotes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;

import co.distrialdana.MutableClock;
import co.distrialdana.PaymentSandboxConfiguration;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-QUO-004: el cliente paga por transferencia en la pasarela de prueba de verdad, que avisa al backend con su firma
 * (12-ux-ui/quote-confirm.md#c3-pagar-por-transferencia). Cada prueba arma su agencia, su catálogo, sus clientes y sus asesores.
 * Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, PaymentSandboxConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class OrderPaymentsTests {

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

	// ------------------------------------------------------------------ pagos

	private static final String WEBHOOKS = "/api/v1/quotes/payments/webhooks/capysoft_sandbox";

	/** La pasarela le avisa a este puerto. */
	@DynamicPropertySource
	static void port(DynamicPropertyRegistry registry) {
		registry.add("server.port", () -> PaymentSandboxConfiguration.PORT);
	}

	@Autowired
	private GenericContainer<?> paymentSandbox;

	private final RestClient gateway = RestClient.create();

	/** Un pedido por transferencia a la sucursal, por $ 152.320. */
	private String transferOrder() {
		MvcTestResult confirmed = confirm(customer, priced(customer),
				"{\"paymentMethod\": \"bank_transfer\", \"deliveryType\": \"registered_address\"}");
		assertThat(confirmed).hasStatus(HttpStatus.CREATED);
		return body(confirmed).get("orderId").asString();
	}

	private MvcTestResult pay(Person who, String orderId) {
		return post(who, ORDERS + "/" + orderId + "/payments", null);
	}

	private String startPayment(String orderId) {
		MvcTestResult started = pay(customer, orderId);
		assertThat(started).hasStatus(HttpStatus.CREATED);
		return body(started).get("paymentId").asString();
	}

	private JsonNode payment(String orderId) {
		return read(get(customer, ORDERS + "/" + orderId)).get("payment");
	}

	/** Lo que haría el cliente en la página de pago. */
	private void atTheGateway(String paymentId, String action) {
		gateway.post()
			.uri(PaymentSandboxConfiguration.url(paymentSandbox) + "/admin/payments/" + paymentId + "/" + action)
			.header("X-Api-Key", PaymentSandboxConfiguration.KEY)
			.retrieve()
			.toBodilessEntity();
	}

	private String statusAtTheGateway(String paymentId) {
		return json.readTree(gateway.get()
			.uri(PaymentSandboxConfiguration.url(paymentSandbox) + "/public/payments/" + paymentId)
			.retrieve()
			.body(String.class)).get("status").asString();
	}

	/** Un aviso como los de la pasarela, firmado con el secreto que se diga. */
	private MvcTestResult webhook(String body, String secret) {
		return mvc.post().uri(WEBHOOKS)
			.header("X-Signature", sign(body, secret))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	private static String notice(String eventId, String paymentId, int sequence, String status, String amount) {
		return "{\"eventId\":\"" + eventId + "\",\"event\":\"payment." + status.toLowerCase(java.util.Locale.ROOT)
				+ "\",\"paymentId\":\"" + paymentId + "\",\"sequence\":" + sequence + ",\"status\":\"" + status
				+ "\",\"amount\":" + amount + ",\"currency\":\"COP\",\"timestamp\":\"2026-12-16T15:05:10.987654Z\"}";
	}

	private static String sign(String body, String secret) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(e);
		}
	}

	private String outcome(String eventId) {
		return jdbc.queryForObject("select outcome from quotes.payment_webhook_event where event_id = ?", String.class,
				eventId);
	}

	@Test
	void theCustomerPaysByTransferAndTheGatewaySaysItWasApproved() {
		String orderId = transferOrder();

		MvcTestResult started = pay(customer, orderId);

		assertThat(started).hasStatus(HttpStatus.CREATED);
		String paymentId = body(started).get("paymentId").asString();
		assertThat(body(started).get("redirectUrl").asString())
			.isEqualTo("http://pasarela.example.test/pay.html?id=" + paymentId);
		assertThat(statusAtTheGateway(paymentId)).isEqualTo("PENDING");
		assertThat(payment(orderId).get("state").asString()).isEqualTo("awaiting");
		assertThat(payment(orderId).get("lastAttemptStatus").asString()).isEqualTo("pending");

		atTheGateway(paymentId, "approve");

		await().atMost(Duration.ofSeconds(15))
			.untilAsserted(() -> assertThat(payment(orderId).get("state").asString()).isEqualTo("paid"));
		JsonNode paid = payment(orderId);
		assertThat(paid.get("lastAttemptStatus").asString()).isEqualTo("approved");
		assertThat(paid.get("paidAt").isNull()).isFalse();
		assertProblem(pay(customer, orderId), HttpStatus.CONFLICT, "order_already_paid");
	}

	@Test
	void afterTheBankDeclinesItTheCustomerPaysAgain() {
		String orderId = transferOrder();
		String first = startPayment(orderId);

		atTheGateway(first, "decline");
		await().atMost(Duration.ofSeconds(15))
			.untilAsserted(() -> assertThat(payment(orderId).get("lastAttemptStatus").asString()).isEqualTo("declined"));
		assertThat(payment(orderId).get("state").asString()).isEqualTo("awaiting");

		String second = startPayment(orderId);
		assertThat(second).isNotEqualTo(first);
		assertThat(payment(orderId).get("lastAttemptStatus").asString()).isEqualTo("pending");
	}

	@Test
	void payingAgainCancelsThePendingAttemptAtTheGateway() {
		String orderId = transferOrder();
		String first = startPayment(orderId);

		String second = startPayment(orderId);

		assertThat(second).isNotEqualTo(first);
		assertThat(statusAtTheGateway(first)).isEqualTo("CANCELLED");
		assertThat(statusAtTheGateway(second)).isEqualTo("PENDING");
		assertThat(jdbc.queryForObject("""
				select count(*) from quotes.order_payment p join quotes.customer_order o using (customer_order_id)
				where o.customer_order_id = cast(? as uuid) and p.status = 'pending'""", Integer.class, orderId))
			.isEqualTo(1);
	}

	@Test
	void onlyTheCustomerPaysAnOrderByTransfer() {
		String orderId = transferOrder();
		String cash = body(confirm(customer, priced(customer), cashAtTheBranch())).get("orderId").asString();

		assertProblem(pay(customer, cash), HttpStatus.CONFLICT, "not_an_online_payment");
		assertThat(pay(shopper(), orderId)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(pay(laura, orderId)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(pay(customer, UUID.randomUUID().toString())).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void aRepeatedOrOldNoticeChangesNothing() {
		String orderId = transferOrder();
		String paymentId = startPayment(orderId);
		String declined = UUID.randomUUID().toString();

		assertThat(webhook(notice(declined, paymentId, 3, "DECLINED", "152320.0000"), PaymentSandboxConfiguration.SECRET))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(webhook(notice(declined, paymentId, 3, "DECLINED", "152320.0000"), PaymentSandboxConfiguration.SECRET))
			.hasStatus(HttpStatus.NO_CONTENT);
		String old = UUID.randomUUID().toString();
		assertThat(webhook(notice(old, paymentId, 1, "PROCESSING", "152320.0000"), PaymentSandboxConfiguration.SECRET))
			.hasStatus(HttpStatus.NO_CONTENT);

		assertThat(payment(orderId).get("lastAttemptStatus").asString()).isEqualTo("declined");
		assertThat(outcome(declined)).isEqualTo("applied");
		assertThat(outcome(old)).isEqualTo("stale");
		assertThat(jdbc.queryForObject("select count(*) from quotes.payment_webhook_event where event_id = ?",
				Integer.class, declined)).isEqualTo(1);
	}

	@Test
	void anApprovalForAnotherAmountDoesNotPayTheOrder() {
		String orderId = transferOrder();
		String paymentId = startPayment(orderId);
		String eventId = UUID.randomUUID().toString();

		assertThat(webhook(notice(eventId, paymentId, 2, "APPROVED", "1000.0000"), PaymentSandboxConfiguration.SECRET))
			.hasStatus(HttpStatus.NO_CONTENT);

		assertThat(payment(orderId).get("state").asString()).isEqualTo("awaiting");
		assertThat(outcome(eventId)).isEqualTo("amount_mismatch");
	}

	@Test
	void aNoticeOfAnUnknownPaymentIsKeptWithoutChangingAnything() {
		String eventId = UUID.randomUUID().toString();

		assertThat(webhook(notice(eventId, "fake_desconocido", 1, "APPROVED", "5000"), PaymentSandboxConfiguration.SECRET))
			.hasStatus(HttpStatus.NO_CONTENT);

		assertThat(outcome(eventId)).isEqualTo("unknown_payment");
	}

	@Test
	void aNoticeWithoutTheRightSignatureIsRejected() {
		String eventId = UUID.randomUUID().toString();

		assertThat(webhook(notice(eventId, "fake_x", 1, "APPROVED", "5000"), "otro-secreto"))
			.hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(jdbc.queryForObject("select count(*) from quotes.payment_webhook_event where event_id = ?",
				Integer.class, eventId)).isZero();
	}

}
