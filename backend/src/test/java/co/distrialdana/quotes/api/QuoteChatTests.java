package co.distrialdana.quotes.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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
import co.distrialdana.quotes.application.QuoteChat;
import co.distrialdana.quotes.application.QuoteDeadlines;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HU-QUO-008: el cliente y el asesor que la tomó conversan dentro de la cotización (12-ux-ui/quote-chat.md). Cada
 * prueba arma su agencia, su catálogo, sus clientes y sus asesores. Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class QuoteChatTests {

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
	private QuoteChat chat;

	@Autowired
	private QuoteDeadlines deadlines;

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
		return post(who, quote, "messages", json.writeValueAsString(java.util.Map.of("body", text)));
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

	private List<String> notices(Person who) {
		return jdbc.queryForList("""
				select n.body from notifications.notification n
				join notifications.notification_type t using (notification_type_id)
				where n.recipient_app_user_id = ? and t.code = 'quote_message_received'
				order by n.created_at""", String.class, who.userId());
	}

	private String number(JsonNode quote) {
		return quote.get("quoteNumber").asString();
	}

	// ------------------------------------------------------------------ conversar

	@Test
	void theCustomerAndTheAdvisorTalkAndTheNewestComesFirst() {
		JsonNode quote = taken();

		MvcTestResult asked = post(customer, quote, "messages",
				"{\"body\": \"  ¿Tienen otra marca?  \", \"quickAction\": \"ask\"}");
		assertThat(asked).hasStatus(HttpStatus.CREATED);
		JsonNode question = body(asked);
		assertThat(question.get("body").asString()).isEqualTo("¿Tienen otra marca?");
		assertThat(question.get("senderType").asString()).isEqualTo("customer");
		assertThat(question.get("quickAction").asString()).isEqualTo("ask");
		assertThat(question.get("readAt").isNull()).isTrue();
		assertThat(question.get("messageId").asString()).isNotBlank();
		clock.advance(Duration.ofSeconds(1));
		JsonNode answer = said(laura, quote, "Sí, la de la casa.");
		assertThat(answer.get("senderType").asString()).isEqualTo("advisor");
		assertThat(answer.get("quickAction").isNull()).isTrue();

		JsonNode seen = conversation(customer, quote);
		assertThat(seen.get(0).get("body").asString()).isEqualTo("Sí, la de la casa.");
		assertThat(seen.get(1).get("body").asString()).isEqualTo("¿Tienen otra marca?");
		assertThat(seen.get(2).get("body").asString()).isEqualTo("Un asesor tomó la solicitud.");
		assertThat(seen.get(2).get("senderType").asString()).isEqualTo("system");
		assertThat(texts(laura, quote)).isEqualTo(texts(customer, quote));
	}

	@Test
	void theOlderOnesComeWithTheCursor() {
		JsonNode quote = taken();
		clock.advance(Duration.ofSeconds(1));
		said(customer, quote, "Uno");
		said(laura, quote, "Dos");
		said(customer, quote, "Tres");

		JsonNode first = body(messages(customer, quote, "?limit=2"));
		assertThat(first.get("items").valueStream().map(message -> message.get("body").asString()))
			.containsExactly("Tres", "Dos");
		String cursor = first.get("nextCursor").asString();
		JsonNode second = body(messages(customer, quote, "?limit=2&after=" + cursor));
		assertThat(second.get("items").valueStream().map(message -> message.get("body").asString()))
			.containsExactly("Uno", "Un asesor tomó la solicitud.");
		assertThat(second.get("nextCursor").isNull()).isTrue();
		assertProblem(messages(customer, quote, "?after=no-es-un-cursor"), HttpStatus.BAD_REQUEST, "invalid_cursor");
		assertProblem(messages(customer, quote, "?limit=101"), HttpStatus.BAD_REQUEST, "invalid_paging");
	}

	/** CA5: nadie más lo ve, aunque adivine el id. */
	@Test
	void onlyTheCustomerAndTheAdvisorWhoTookItSeeTheChat() {
		JsonNode quote = taken();
		said(customer, quote, "Hola");
		Person stranger = shopper();

		for (Person other : List.of(stranger, pedro)) {
			assertProblem(messages(other, quote, ""), HttpStatus.NOT_FOUND, "quote_not_found");
			assertProblem(say(other, quote, "Hola"), HttpStatus.NOT_FOUND, "quote_not_found");
			assertProblem(post(other, quote, "messages/read", null), HttpStatus.NOT_FOUND, "quote_not_found");
		}
		assertThat(messages(admin, quote, "")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(texts(customer, quote)).containsExactly("Hola", "Un asesor tomó la solicitud.");
	}

	@Test
	void theChatOpensWhenTakenAndClosesWhenItEnds() {
		JsonNode quote = request(customer);
		assertThat(conversation(customer, quote)).isEmpty();
		MvcTestResult early = say(customer, quote, "¿Hay alguien?");
		assertProblem(early, HttpStatus.CONFLICT, "chat_closed");
		assertThat(body(early).get("quoteStatus").asString()).isEqualTo("in_review");

		assertThat(post(laura, quote, "take", null)).hasStatusOk();
		said(laura, quote, "Ya te atiendo.");
		assertThat(post(customer, quote, "cancel", null)).hasStatusOk();

		MvcTestResult late = say(customer, quote, "Perdón, me equivoqué");
		assertProblem(late, HttpStatus.CONFLICT, "chat_closed");
		assertThat(body(late).get("quoteStatus").asString()).isEqualTo("cancelled");
		assertThat(texts(customer, quote)).first().isEqualTo("Se canceló: la canceló el cliente.");
		// Se sigue viendo y se puede marcar como leída
		assertThat(post(customer, quote, "messages/read", null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(conversation(customer, quote).get(1).get("readAt").isNull()).isFalse();
	}

	@Test
	void theTextIsCheckedWithoutTheSpacesAround() {
		JsonNode quote = taken();

		assertProblem(say(customer, quote, "   "), HttpStatus.BAD_REQUEST, "validation_failed");
		assertProblem(say(customer, quote, "x".repeat(2001)), HttpStatus.BAD_REQUEST, "validation_failed");
		assertProblem(post(customer, quote, "messages", "{\"body\": \"Hola\", \"quickAction\": \"confirm\"}"),
				HttpStatus.BAD_REQUEST, "validation_failed");
		assertThat(say(customer, quote, "  " + "x".repeat(2000) + "  ")).hasStatus(HttpStatus.CREATED);
		assertThat(conversation(customer, quote).get(0).get("body").asString()).hasSize(2000);
	}

	@Test
	void readingMarksOnlyTheMessagesOfTheOtherPerson() {
		JsonNode quote = taken();
		clock.advance(Duration.ofSeconds(1));
		said(customer, quote, "Hola");
		said(customer, quote, "¿Me ayudas?");
		said(laura, quote, "Claro");

		assertThat(post(laura, quote, "messages/read", null)).hasStatus(HttpStatus.NO_CONTENT);

		JsonNode seen = conversation(customer, quote);
		assertThat(seen.get(0).get("readAt").isNull()).as("el de Laura").isTrue();
		assertThat(seen.get(1).get("readAt").isNull()).as("el segundo del cliente").isFalse();
		assertThat(seen.get(2).get("readAt").isNull()).as("el primero del cliente").isFalse();
		assertThat(seen.get(3).get("readAt").isNull()).as("el del sistema").isTrue();
		// Otra vez no falla
		assertThat(post(laura, quote, "messages/read", null)).hasStatus(HttpStatus.NO_CONTENT);
	}

	// ------------------------------------------------------------------ los mensajes del sistema

	@Test
	void eachChangeLeavesAMessageThatTheNextAdvisorAlsoSees() {
		JsonNode quote = taken();
		clock.advance(Duration.ofSeconds(1));
		said(customer, quote, "¿Lo tienen en caja grande?");
		assertThat(post(laura, quote, "release", null)).hasStatusOk();
		clock.advance(Duration.ofSeconds(1));
		MvcTestResult retaken = post(pedro, quote, "take", null);
		assertThat(retaken).hasStatusOk();
		clock.advance(Duration.ofSeconds(1));
		long itemId = body(retaken).get("items").get(0).get("quoteItemId").asLong();
		assertThat(mvc.post().uri(QUOTES + "/" + id(quote) + "/price").header(HttpHeaders.AUTHORIZATION, pedro.token())
			.header(HttpHeaders.IF_MATCH, retaken.getResponse().getHeader(HttpHeaders.ETAG))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"items\": [{\"quoteItemId\": " + itemId + ", \"pricePerBox\": \"45000\"}]}")).hasStatusOk();
		clock.advance(Duration.ofSeconds(1));
		MvcTestResult ordered = post(customer, quote, "confirm",
				"{\"paymentMethod\": \"cash_on_delivery\", \"deliveryType\": \"registered_address\"}");
		assertThat(ordered).hasStatus(HttpStatus.CREATED);

		assertThat(texts(pedro, quote)).containsExactly(
				"Se confirmó como el pedido " + body(ordered).get("orderNumber").asString() + ".",
				"La cotización tiene precios.", "Un asesor tomó la solicitud.",
				"El asesor la devolvió a pendientes. Otro asesor la va a atender.", "¿Lo tienen en caja grande?",
				"Un asesor tomó la solicitud.");
		assertProblem(messages(laura, quote, ""), HttpStatus.NOT_FOUND, "quote_not_found");
		assertProblem(say(customer, quote, "Gracias"), HttpStatus.CONFLICT, "chat_closed");
	}

	@Test
	void goingBackToTheCartAndExpiringAlsoLeaveTheirMessage() {
		JsonNode returned = taken();
		clock.advance(Duration.ofSeconds(1));
		assertThat(post(customer, returned, "return-to-cart", null)).hasStatusOk();
		assertThat(texts(customer, returned)).first().isEqualTo("Volvió al carrito para ajustar las cantidades.");

		assertThat(cart("DELETE", "/items", customer, null)).hasStatusOk();
		JsonNode expired = taken();
		jdbc.update("update quotes.quote set review_expires_at = ? where quote_id = ?::uuid",
				Timestamp.from(clock.instant().minusSeconds(1)), id(expired));
		clock.advance(Duration.ofSeconds(1));
		deadlines.run();
		assertThat(texts(customer, expired)).first().isEqualTo("Venció sin respuesta.");
	}

	// ------------------------------------------------------------------ el aviso con espera

	@Test
	void aMessageUnreadForAMinuteSendsOneNoticePerConversation() {
		JsonNode quote = taken();
		said(customer, quote, "Hola");
		said(customer, quote, "¿Sigues ahí?");

		chat.notifyUnread();
		assertThat(notices(laura)).as("todavía no pasa el minuto").isEmpty();

		clock.advance(Duration.ofMinutes(1));
		chat.notifyUnread();
		await().atMost(Duration.ofSeconds(10))
			.until(() -> notices(laura).size() == 1);
		assertThat(notices(laura)).containsExactly("Tienda de Ejemplo te escribió en " + number(quote) + ".");

		// Mientras no lea, los que siguen no avisan otra vez
		said(customer, quote, "¿Hola?");
		clock.advance(Duration.ofMinutes(2));
		chat.notifyUnread();
		// Lee, y el siguiente sí vuelve a avisar
		assertThat(post(laura, quote, "messages/read", null)).hasStatus(HttpStatus.NO_CONTENT);
		said(customer, quote, "Gracias");
		clock.advance(Duration.ofMinutes(1));
		chat.notifyUnread();
		await().atMost(Duration.ofSeconds(10)).until(() -> notices(laura).size() == 2);
		assertThat(notices(customer)).isEmpty();
	}

	@Test
	void theCustomerIsToldWhenTheAdvisorWritesAndNothingIfItIsRead() {
		JsonNode quote = taken();
		said(laura, quote, "Ya te envío los precios.");
		said(customer, quote, "Gracias");
		assertThat(post(laura, quote, "messages/read", null)).hasStatus(HttpStatus.NO_CONTENT);

		clock.advance(Duration.ofMinutes(1));
		chat.notifyUnread();

		await().atMost(Duration.ofSeconds(10)).until(() -> notices(customer).size() == 1);
		assertThat(notices(customer)).containsExactly("Tu asesor te escribió en " + number(quote) + ".");
		assertThat(notices(laura)).isEmpty();
	}

	@Test
	void noNoticeIfTheAdvisorLeftItOrItEnded() {
		JsonNode released = taken();
		said(customer, released, "Hola");
		assertThat(post(laura, released, "release", null)).hasStatusOk();
		assertThat(post(customer, released, "cancel", null)).hasStatusOk();

		clock.advance(Duration.ofMinutes(1));
		chat.notifyUnread();
		chat.notifyUnread();

		assertThat(jdbc.queryForObject("""
				select count(*) from quotes.quote_message
				where quote_id = ?::uuid and sender_type <> 'system' and notified_at is null""", Integer.class,
				id(released))).as("quedan revisados").isZero();
		assertThat(notices(laura)).isEmpty();
		assertThat(notices(pedro)).isEmpty();
	}

	@Test
	void twoWorkersAtOnceSendOneNotice() {
		JsonNode quote = taken();
		said(customer, quote, "Hola");
		clock.advance(Duration.ofMinutes(1));

		CompletableFuture.allOf(CompletableFuture.runAsync(chat::notifyUnread),
				CompletableFuture.runAsync(chat::notifyUnread)).join();

		await().atMost(Duration.ofSeconds(10)).until(() -> notices(laura).size() == 1);
		await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).until(() -> notices(laura).size() == 1);
	}

}
