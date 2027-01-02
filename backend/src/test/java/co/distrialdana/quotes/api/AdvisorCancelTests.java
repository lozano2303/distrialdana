package co.distrialdana.quotes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.quotes.QuoteCancelled;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-QUO-014: el asesor que la tomó cancela la cotización si el cliente lleva 15 minutos sin contestarle en el chat
 * (12-ux-ui/quote-advisor-cancel.md). Cada prueba arma su agencia, su catálogo, sus clientes y sus asesores. Todos los
 * datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class AdvisorCancelTests {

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
	private ApplicationEventPublisher events;

	@Autowired
	private TransactionTemplate tx;

	private int agency;

	private UUID oats;

	private Person customer;

	private Person laura;

	private Person pedro;

	private Person admin;

	/** Una cuenta con su token. */
	private record Person(UUID userId, String token) {
	}

	@BeforeEach
	void setUp() {
		// Un martes al mediodía: en horario laboral, para que los plazos no estorben
		clock.set(Instant.now().atZone(COLOMBIA).with(LocalTime.NOON).toInstant());
		agency = jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id)
				values (?, (select min(municipality_id) from locations.municipality)) returning agency_id""", Integer.class,
				"Agencia Ficticia " + UUID.randomUUID());
		oats = presentation();
		customer = shopper();
		laura = staff("sales_advisor", "Laura");
		pedro = staff("sales_advisor", "Pedro");
		admin = staff("admin", "Marta");
	}

	private UUID presentation() {
		String tag = UUID.randomUUID().toString();
		UUID presentation = jdbc.queryForObject("""
				with l as (select min(product_line_id) as id from catalog.product_line),
				c as (insert into catalog.category (product_line_id, name) select id, ? from l returning category_id),
				s as (insert into catalog.segment (category_id, name) select category_id, ? from c returning segment_id),
				a as (insert into catalog.partner (product_line_id, name) select id, ? from l returning partner_id),
				b as (insert into catalog.brand (partner_id, name) select partner_id, ? from a returning brand_id),
				p as (insert into catalog.product (brand_id, segment_id, commercial_name, slug)
				      select brand_id, segment_id, 'Galletas de Ejemplo', ? from b, s returning product_id)
				insert into catalog.presentation (product_id, reference, short_name, units_per_box)
				select product_id, ?, 'GALL X6', 12 from p returning presentation_id""", UUID.class, tag, tag, tag, tag,
				"p-" + tag, "R-" + tag.substring(0, 8));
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

	private Person staff(String role, String firstName) {
		UUID id = jdbc.queryForObject("""
				insert into security.app_user (user_status_id, user_type, email)
				values ((select user_status_id from security.user_status where code = 'active'), 'internal', ?)
				returning app_user_id""", UUID.class, "asesor-" + UUID.randomUUID() + "@example.com");
		jdbc.update("insert into security.user_profile (app_user_id, first_name, last_name) values (?, ?, 'Ficticia')",
				id, firstName);
		jdbc.update("insert into security.user_role (app_user_id, role_id) select ?, role_id from security.role where code = ?",
				id, role);
		jdbc.update("insert into locations.agency_staff (app_user_id, agency_id) values (?, ?)", id, agency);
		return new Person(id, token(id, role));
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

	/** El cliente pide 2 cajas de avena. */
	private JsonNode request(Person who) {
		assertThat(cart("PUT", "/items/" + oats, who, "{\"boxes\": 2}")).hasStatusOk();
		MvcTestResult sent = cart("POST", "/submit", who, null);
		assertThat(sent).hasStatus(HttpStatus.CREATED);
		return body(sent);
	}

	/** Enviada y tomada por Laura. */
	private JsonNode taken() {
		JsonNode quote = request(customer);
		assertThat(post(laura, quote, "take", null)).hasStatusOk();
		return quote;
	}

	private JsonNode body(MvcTestResult result) {
		return json.readTree(result.getResponse().getContentAsByteArray());
	}

	private MvcTestResult post(Person who, JsonNode quote, String action, String body) {
		var request = mvc.post().uri(QUOTES + "/" + id(quote) + "/" + action).header(HttpHeaders.AUTHORIZATION, who.token());
		return (body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body)).exchange();
	}

	private MvcTestResult say(Person who, JsonNode quote, String text) {
		return post(who, quote, "messages", json.writeValueAsString(Map.of("body", text)));
	}

	private JsonNode said(Person who, JsonNode quote, String text) {
		MvcTestResult sent = say(who, quote, text);
		assertThat(sent).hasStatus(HttpStatus.CREATED);
		clock.advance(Duration.ofSeconds(1));
		return body(sent);
	}

	private MvcTestResult messages(Person who, JsonNode quote, String query) {
		return mvc.get().uri(QUOTES + "/" + id(quote) + "/messages" + query).header(HttpHeaders.AUTHORIZATION, who.token())
			.exchange();
	}

	private JsonNode conversation(Person who, JsonNode quote) {
		MvcTestResult list = messages(who, quote, "?limit=100");
		assertThat(list).hasStatusOk();
		return body(list).get("items");
	}

	/** Los textos, del más nuevo al más viejo. */
	private List<String> texts(Person who, JsonNode quote) {
		return conversation(who, quote).valueStream().map(message -> message.get("body").asString()).toList();
	}

	private static String id(JsonNode quote) {
		return quote.get("quoteId").asString();
	}

	private void assertProblem(MvcTestResult result, HttpStatus status, String code) {
		assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
	}

	private List<Map<String, Object>> notices(Person who, String type) {
		return jdbc.queryForList("""
				select n.body, n.link_path from notifications.notification n
				join notifications.notification_type t using (notification_type_id)
				where n.recipient_app_user_id = ? and t.code = ?""", who.userId(), type);
	}

	private String number(JsonNode quote) {
		return quote.get("quoteNumber").asString();
	}

	private MvcTestResult cancel(Person who, JsonNode quote, String reason) {
		return post(who, quote, "cancel", "{\"reason\": \"" + reason + "\"}");
	}

	/** Tomada por Laura, que le escribió al cliente hace 15 minutos. */
	private JsonNode unanswered() {
		JsonNode quote = taken();
		say(laura, quote, "¿Te sirve otra marca?");
		clock.advance(Duration.ofMinutes(15));
		return quote;
	}

	private MvcTestResult price(Person advisor, JsonNode quote) {
		MvcTestResult seen = see(advisor, quote);
		long itemId = body(seen).get("items").get(0).get("quoteItemId").asLong();
		return mvc.post().uri(QUOTES + "/" + id(quote) + "/price").header(HttpHeaders.AUTHORIZATION, advisor.token())
			.header(HttpHeaders.IF_MATCH, seen.getResponse().getHeader(HttpHeaders.ETAG))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"items\": [{\"quoteItemId\": " + itemId + ", \"pricePerBox\": \"45000\"}]}")
			.exchange();
	}

	private MvcTestResult see(Person who, JsonNode quote) {
		return mvc.get().uri(QUOTES + "/" + id(quote)).header(HttpHeaders.AUTHORIZATION, who.token()).exchange();
	}

	private Map<String, Object> row(JsonNode quote) {
		return jdbc.queryForMap("""
				select s.code as status, q.cancel_reason::text as cancel_reason, q.cancelled_by, q.cancelled_at,
				       q.next_reminder_at, q.review_expires_at, q.offer_reminder_at, q.offer_expires_at
				from quotes.quote q join quotes.quote_status s using (quote_status_id)
				where q.quote_id = ?::uuid""", id(quote));
	}

	private int reserved() {
		return jdbc.queryForObject(
				"select coalesce(sum(boxes), 0) from catalog.stock_reservation where presentation_id = ?", Integer.class,
				oats);
	}

	private List<Map<String, Object>> incidents(JsonNode quote) {
		return jdbc.queryForList("""
				select customer_id::text, incident_type::text, source_module, reason, created_by
				from customers.customer_incident where source_id = ?::uuid""", id(quote));
	}

	/** No cambió nada: sigue abierta, con sus cajas apartadas. */
	private void assertStillOpen(JsonNode quote) {
		assertThat(row(quote).get("status")).isEqualTo("in_review");
		assertThat(reserved()).isEqualTo(2);
	}

	// ------------------------------------------------------------------ cancelar

	@Test
	void theAdvisorCancelsWhenTheCustomerDoesNotAnswer() {
		JsonNode quote = unanswered();

		MvcTestResult cancelled = cancel(laura, quote, "customer_inactive");

		assertThat(cancelled).hasStatusOk();
		assertThat(body(cancelled).get("status").asString()).isEqualTo("cancelled");
		assertThat(body(cancelled).get("cancelReason").asString()).isEqualTo("customer_inactive");
		Map<String, Object> row = row(quote);
		assertThat(row).containsEntry("cancel_reason", "customer_inactive").containsEntry("cancelled_by", laura.userId());
		assertThat(((Timestamp) row.get("cancelled_at")).toInstant()).isEqualTo(clock.instant());
		assertThat(row.get("next_reminder_at")).isNull();
		assertThat(row.get("review_expires_at")).isNull();
		assertThat(reserved()).isZero();
		assertThat(texts(customer, quote)).first().isEqualTo("Se canceló: el cliente no respondió.");
		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(notices(customer, "quote_cancelled_by_advisor")).hasSize(1));
		assertThat(notices(customer, "quote_cancelled_by_advisor").getFirst())
			.containsEntry("body", "Tu asesor canceló la cotización " + number(quote)
					+ " porque no recibió respuesta. Tus cajas quedaron libres.")
			.containsEntry("link_path", "/cotizaciones/" + id(quote));
		assertThat(notices(laura, "quote_cancelled")).as("la canceló ella").isEmpty();
		assertThat(incidents(quote)).as("la inactividad no suma").isEmpty();
	}

	@Test
	void aPricedOneIsAlsoCancelled() {
		JsonNode quote = taken();
		assertThat(price(laura, quote)).hasStatusOk();
		say(laura, quote, "¿La confirmas?");
		clock.advance(Duration.ofMinutes(15));

		assertThat(cancel(laura, quote, "customer_inactive")).hasStatusOk();

		Map<String, Object> row = row(quote);
		assertThat(row).containsEntry("status", "cancelled");
		assertThat(row.get("offer_reminder_at")).isNull();
		assertThat(row.get("offer_expires_at")).isNull();
		assertThat(reserved()).isZero();
	}

	/** Suma una incidencia con la nota, y al cliente no se le dice. */
	@Test
	void aPossibleFalseOrderAddsAnIncidentThatTheCustomerDoesNotSee() {
		JsonNode quote = unanswered();

		MvcTestResult cancelled = post(laura, quote, "cancel",
				"{\"reason\": \"possible_false_order\", \"note\": \"  El teléfono no existe.  \"}");

		assertThat(cancelled).hasStatusOk();
		assertThat(body(cancelled).get("cancelReason").asString()).isEqualTo("possible_false_order");
		assertThat(row(quote)).containsEntry("cancel_reason", "possible_false_order");
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(incidents(quote)).hasSize(1));
		assertThat(incidents(quote).getFirst()).containsEntry("incident_type", "false_order")
			.containsEntry("customer_id", quote.get("branch").get("customerId").asString())
			.containsEntry("source_module", "quotes")
			.containsEntry("reason", "El teléfono no existe.")
			.containsEntry("created_by", laura.userId());

		assertThat(body(see(laura, quote)).get("cancelReason").asString()).isEqualTo("possible_false_order");
		assertThat(body(see(customer, quote)).get("cancelReason").asString()).isEqualTo("customer_inactive");
		assertThat(texts(customer, quote)).first().isEqualTo("Se canceló: el cliente no respondió.");
		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(notices(customer, "quote_cancelled_by_advisor")).hasSize(1));
	}

	/** El Outbox puede entregarlo otra vez. */
	@Test
	void theSameEventTwiceAddsOneIncidentAndOneNotice() {
		JsonNode quote = request(customer);
		QuoteCancelled event = new QuoteCancelled(UUID.randomUUID(), UUID.fromString(id(quote)), number(quote),
				"Tienda de Ejemplo", laura.userId(),
				UUID.fromString(quote.get("branch").get("customerId").asString()), customer.userId(),
				"possible_false_order", null);

		tx.executeWithoutResult(t -> events.publishEvent(event));
		tx.executeWithoutResult(t -> events.publishEvent(event));

		// Las dos entregas terminaron en los dos que la escuchan
		await().atMost(Duration.ofSeconds(10))
			.until(() -> jdbc.queryForObject("""
					select count(*) from platform.event_publication
					where serialized_event like ? and completion_date is not null""", Integer.class,
					"%" + event.eventId() + "%") == 4);
		assertThat(incidents(quote)).hasSize(1);
		assertThat(incidents(quote).getFirst().get("reason")).isNull();
		assertThat(notices(customer, "quote_cancelled_by_advisor")).hasSize(1);
	}

	/** HU-CUS-003: la tercera suspende las reservas, y lo que ya tenía cotizado sigue su curso. */
	@Test
	void aSuspendedBusinessFinishesItsOpenQuoteButDoesNotReserveMore() {
		JsonNode open = taken();
		UUID branch = UUID.fromString(open.get("branch").get("customerId").asString());
		assertThat(price(laura, open)).hasStatusOk();
		JsonNode falseOne = request(customer);
		assertThat(post(laura, falseOne, "take", null)).hasStatusOk();
		jdbc.update("""
				insert into customers.customer_incident (customer_id, incident_type, source_module, source_id,
				  source_event_id, created_at)
				select ?, 'false_order', 'quotes', uuidv7(), uuidv7(), ? from generate_series(1, 2)""", branch,
				Timestamp.from(clock.instant()));
		say(laura, falseOne, "¿Sigues ahí?");
		clock.advance(Duration.ofMinutes(15));

		assertThat(cancel(laura, falseOne, "possible_false_order")).hasStatusOk();

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertProblem(cart("PUT", "/items/" + oats, customer, "{\"boxes\": 1}"),
					HttpStatus.CONFLICT, "branch_cannot_reserve"));
		assertThat(cart("PUT", "/items/" + oats, customer, "{\"boxes\": 1}")).bodyJson().extractingPath("$.detail")
			.isEqualTo("Tu cuenta no puede apartar cajas por ahora. Escríbele a tu asesor.");
		assertProblem(post(customer, open, "return-to-cart", null), HttpStatus.CONFLICT, "branch_cannot_reserve");
		assertThat(say(customer, open, "La confirmo")).hasStatus(HttpStatus.CREATED);
		assertThat(post(customer, open, "confirm",
				"{\"paymentMethod\": \"cash_on_delivery\", \"deliveryType\": \"registered_address\"}"))
			.hasStatus(HttpStatus.CREATED);
	}

	@Test
	void itDoesNotCountAsACancellationOfTheCustomer() {
		JsonNode quote = unanswered();
		assertThat(cancel(laura, quote, "customer_inactive")).hasStatusOk();

		JsonNode cart = body(mvc.get().uri(CART).header(HttpHeaders.AUTHORIZATION, customer.token()).exchange());

		assertThat(cart.get("cancellationsLeftToday").asInt()).isEqualTo(3);
	}

	// ------------------------------------------------------------------ los 15 minutos

	@Test
	void withoutAMessageFromTheAdvisorItCannotBeCancelled() {
		JsonNode quote = taken();
		clock.advance(Duration.ofHours(1));
		assertProblem(cancel(laura, quote, "customer_inactive"), HttpStatus.CONFLICT, "customer_not_asked");

		// El cliente es el que está esperando
		say(customer, quote, "¿Sigues ahí?");
		clock.advance(Duration.ofHours(1));
		assertProblem(cancel(laura, quote, "possible_false_order"), HttpStatus.CONFLICT, "customer_not_asked");
		assertStillOpen(quote);
	}

	@Test
	void theFifteenMinutesCountFromTheFirstUnansweredMessage() {
		JsonNode quote = taken();
		say(customer, quote, "Hola");
		clock.advance(Duration.ofMinutes(1));
		Instant asked = clock.instant();
		say(laura, quote, "¿Te sirve otra marca?");
		clock.advance(Duration.ofMinutes(14));
		say(laura, quote, "¿Sigues ahí?");
		clock.advance(Duration.ofSeconds(59));

		MvcTestResult early = cancel(laura, quote, "possible_false_order");
		assertProblem(early, HttpStatus.CONFLICT, "customer_not_inactive");
		assertThat(Instant.parse(body(early).get("cancellableAt").asString()))
			.isEqualTo(asked.plus(Duration.ofMinutes(15)));
		assertStillOpen(quote);

		clock.advance(Duration.ofSeconds(1));
		assertThat(cancel(laura, quote, "customer_inactive")).hasStatusOk();
	}

	@Test
	void ifTheCustomerAnswersItStartsOver() {
		JsonNode quote = unanswered();
		say(customer, quote, "Sí, esa me sirve");
		clock.advance(Duration.ofSeconds(1));
		assertProblem(cancel(laura, quote, "customer_inactive"), HttpStatus.CONFLICT, "customer_not_asked");

		say(laura, quote, "¿Cuántas cajas?");
		clock.advance(Duration.ofMinutes(14));
		assertProblem(cancel(laura, quote, "customer_inactive"), HttpStatus.CONFLICT, "customer_not_inactive");
		assertStillOpen(quote);
	}

	/** Mientras estuvo en pendientes el cliente no podía contestar. */
	@Test
	void theMessagesFromBeforeItWasTakenDoNotCount() {
		JsonNode quote = unanswered();
		assertThat(post(laura, quote, "release", null)).hasStatusOk();
		assertThat(post(pedro, quote, "take", null)).hasStatusOk();
		assertProblem(cancel(pedro, quote, "customer_inactive"), HttpStatus.CONFLICT, "customer_not_asked");

		assertThat(post(pedro, quote, "release", null)).hasStatusOk();
		clock.advance(Duration.ofSeconds(1));
		assertThat(post(laura, quote, "take", null)).hasStatusOk();
		assertProblem(cancel(laura, quote, "customer_inactive"), HttpStatus.CONFLICT, "customer_not_asked");
		assertStillOpen(quote);
	}

	// ------------------------------------------------------------------ quién y con qué

	@Test
	void onlyTheAdvisorWhoTookItCancels() {
		JsonNode quote = unanswered();
		assertProblem(cancel(pedro, quote, "customer_inactive"), HttpStatus.FORBIDDEN, "forbidden");
		assertThat(cancel(admin, quote, "customer_inactive")).hasStatus(HttpStatus.FORBIDDEN);
		assertStillOpen(quote);

		assertThat(post(laura, quote, "release", null)).hasStatusOk();
		assertProblem(cancel(laura, quote, "customer_inactive"), HttpStatus.FORBIDDEN, "forbidden");
		assertStillOpen(quote);
		assertProblem(cancel(laura, json.readTree("{\"quoteId\": \"" + UUID.randomUUID() + "\"}"), "customer_inactive"),
				HttpStatus.NOT_FOUND, "quote_not_found");
	}

	@Test
	void oneThatEndedSaysHow() {
		JsonNode quote = unanswered();
		assertThat(post(customer, quote, "cancel", null)).hasStatusOk();

		MvcTestResult late = cancel(laura, quote, "possible_false_order");

		assertProblem(late, HttpStatus.CONFLICT, "quote_closed");
		assertThat(body(late).get("quoteStatus").asString()).isEqualTo("cancelled");
		assertThat(row(quote)).containsEntry("cancel_reason", "customer_request");
	}

	@Test
	void eachPersonSendsOnlyTheirOwnReason() {
		JsonNode quote = unanswered();
		for (String invalid : List.of("{}", "{\"motive\": \"other\"}",
				"{\"reason\": \"customer_inactive\", \"motive\": \"other\"}",
				"{\"reason\": \"customer_inactive\", \"note\": \"No contesta\"}",
				"{\"reason\": \"customer_request\"}",
				"{\"reason\": \"possible_false_order\", \"note\": \"" + "x".repeat(251) + "\"}")) {
			assertProblem(post(laura, quote, "cancel", invalid), HttpStatus.BAD_REQUEST, "validation_failed");
		}
		assertProblem(post(laura, quote, "cancel", null), HttpStatus.BAD_REQUEST, "validation_failed");
		for (String invalid : List.of("{\"reason\": \"customer_inactive\"}",
				"{\"motive\": \"other\", \"note\": \"Me equivoqué\"}")) {
			assertProblem(post(customer, quote, "cancel", invalid), HttpStatus.BAD_REQUEST, "validation_failed");
		}
		assertStillOpen(quote);
	}

	// ------------------------------------------------------------------ a la vez

	@Test
	void ifTheCustomerAnswersWhileItIsCancelledOnlyOneHappens() {
		JsonNode quote = unanswered();

		var answer = CompletableFuture.supplyAsync(() -> say(customer, quote, "Aquí estoy").getResponse().getStatus());
		var cancelled = CompletableFuture
			.supplyAsync(() -> cancel(laura, quote, "customer_inactive").getResponse().getStatus());

		// Contestó a tiempo y sigue abierta, o se canceló y el chat ya está cerrado
		assertThat(List.of(answer.join(), cancelled.join())).isIn(List.of(201, 409), List.of(409, 200));
	}

	@Test
	void ifTheCustomerConfirmsWhileItIsCancelledOnlyOneHappens() {
		JsonNode quote = taken();
		assertThat(price(laura, quote)).hasStatusOk();
		say(laura, quote, "¿La confirmas?");
		clock.advance(Duration.ofMinutes(15));

		var confirmed = CompletableFuture.supplyAsync(() -> post(customer, quote, "confirm",
				"{\"paymentMethod\": \"cash_on_delivery\", \"deliveryType\": \"registered_address\"}")
			.getResponse()
			.getStatus());
		var cancelled = CompletableFuture
			.supplyAsync(() -> cancel(laura, quote, "customer_inactive").getResponse().getStatus());

		assertThat(List.of(confirmed.join(), cancelled.join())).isIn(List.of(201, 409), List.of(409, 200));
		assertThat(reserved()).isZero();
	}

}
