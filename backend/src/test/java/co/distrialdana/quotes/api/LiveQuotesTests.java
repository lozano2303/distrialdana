package co.distrialdana.quotes.api;

import static co.distrialdana.realtime.StompTestClient.settle;
import static co.distrialdana.realtime.StompTestClient.subscribe;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.test.context.ActiveProfiles;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.quotes.application.AdvisorQuotes;
import co.distrialdana.quotes.application.MyCart;
import co.distrialdana.quotes.application.MyOrders;
import co.distrialdana.quotes.application.MyQuotes;
import co.distrialdana.quotes.application.QuoteChat;
import co.distrialdana.quotes.application.QuoteDeadlines;
import co.distrialdana.quotes.application.QuoteView;
import co.distrialdana.quotes.domain.QuotePricing.PriceLine;
import co.distrialdana.realtime.RealtimeSignals;
import co.distrialdana.realtime.StompTestClient;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;

/**
 * Lo que el asesor y el cliente ven cambiar sin recargar (12-ux-ui/quote-pricing.md#en-vivo): las pendientes, por la
 * cola personal de cada asesor, y la cotización abierta. Los cambios pasan por los servicios de verdad y llegan por STOMP. Todos los datos
 * son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "spring.flyway.enabled=true")
@ActiveProfiles("realtime")
class LiveQuotesTests {

	private static final long WAIT_SECONDS = 10;

	@LocalServerPort
	private int port;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private TestSessions testSessions;

	@Autowired
	private MyCart carts;

	@Autowired
	private MyQuotes quotes;

	@Autowired
	private AdvisorQuotes advisors;

	@Autowired
	private MyOrders orders;

	@Autowired
	private MutableClock clock;

	@Autowired
	private QuoteDeadlines deadlines;

	@Autowired
	private QuoteChat chat;

	private StompTestClient client;

	private int agency;

	private UUID oats;

	private UUID buyer;

	private UUID laura;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		client = new StompTestClient(port);
		await().atMost(Duration.ofSeconds(WAIT_SECONDS))
			.until(() -> jdbc.queryForObject(
					"select count(*) from pg_stat_activity where query ilike 'LISTEN " + RealtimeSignals.CHANNEL + "%'",
					Integer.class) > 0);
		agency = newAgency();
		oats = presentation();
		buyer = shopper();
		laura = advisor(agency);
	}

	@AfterEach
	void tearDown() {
		client.close();
	}

	private int newAgency() {
		return jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id)
				values (?, (select min(municipality_id) from locations.municipality)) returning agency_id""", Integer.class,
				"Agencia Ficticia " + UUID.randomUUID());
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
		jdbc.update("insert into catalog.presentation_stock (presentation_id, agency_id, boxes_in_stock) values (?, ?, 10)",
				presentation, agency);
		return presentation;
	}

	private UUID shopper() {
		UUID owner = UUID.randomUUID();
		UUID registration = jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name, business_name,
				  phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', ?, 'Comercializadora de Ejemplo', 'Tienda de Ejemplo', '3000000000',
				  'tienda@example.com', 'approved', ?, ?)
				returning business_registration_id""", UUID.class, owner,
				"7" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L) + "-1", UUID.randomUUID(),
				Timestamp.from(clock.instant()));
		UUID customer = jdbc.queryForObject("""
				insert into customers.customer (erp_code, business_name, agency_id) values (?, 'Tienda de Ejemplo', ?)
				returning customer_id""", UUID.class, "C-" + UUID.randomUUID().toString().substring(0, 8), agency);
		jdbc.update("""
				insert into customers.business_registration_branch (business_registration_id, address, municipality_id,
				  customer_id) values (?, 'Calle 1 # 2-3', (select min(municipality_id) from locations.municipality), ?)""",
				registration, customer);
		return owner;
	}

	private UUID advisor(Integer agencyId) {
		UUID id = jdbc.queryForObject("""
				insert into security.app_user (user_status_id, user_type, email)
				values ((select user_status_id from security.user_status where code = 'active'), 'internal', ?)
				returning app_user_id""", UUID.class, "asesor-" + UUID.randomUUID() + "@example.com");
		jdbc.update("insert into security.user_profile (app_user_id, first_name, last_name) values (?, 'Laura', 'Ficticia')",
				id);
		jdbc.update("""
				insert into security.user_role (app_user_id, role_id)
				select ?, role_id from security.role where code = 'sales_advisor'""", id);
		if (agencyId != null) {
			jdbc.update("insert into locations.agency_staff (app_user_id, agency_id) values (?, ?)", id, agencyId);
		}
		return id;
	}

	private StompSession connectAs(UUID userId, String role) throws Exception {
		return client.connect(testSessions.issue(userId, List.of(role), clock.instant()));
	}

	private static final String REQUESTS = "/user/queue/quote-requests";

	/** El cliente envía 2 cajas de avena. */
	private UUID request() {
		carts.putItem(buyer, tag(), oats, 2);
		return carts.submit(buyer, tag()).quote().quoteId();
	}

	private String tag() {
		return "\"" + carts.see(buyer).version() + "\"";
	}

	private static Map<String, Object> next(BlockingQueue<Map<String, Object>> received) throws InterruptedException {
		Map<String, Object> message = received.poll(WAIT_SECONDS, TimeUnit.SECONDS);
		assertThat(message).as("llegó un mensaje").isNotNull();
		return message;
	}

	private static void nothingMore(BlockingQueue<Map<String, Object>> received) throws InterruptedException {
		assertThat(received.poll(1, TimeUnit.SECONDS)).isNull();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> data(Map<String, Object> message) {
		return (Map<String, Object>) message.get("data");
	}

	@Test
	void theAdvisorsOfTheAgencySeeTheRequestsComeAndGo() throws Exception {
		BlockingQueue<Map<String, Object>> pending = subscribe(connectAs(advisor(agency), "sales_advisor"), REQUESTS);
		BlockingQueue<Map<String, Object>> headquarters = subscribe(connectAs(advisor(null), "sales_advisor"), REQUESTS);
		BlockingQueue<Map<String, Object>> otherAgency = subscribe(connectAs(advisor(newAgency()), "sales_advisor"),
				REQUESTS);
		BlockingQueue<Map<String, Object>> customer = subscribe(connectAs(buyer, "customer"), REQUESTS);
		settle();

		UUID quote = request();
		Map<String, Object> created = next(pending);
		assertThat(created).containsEntry("type", "quote_request_created");
		assertThat(data(created)).isEqualTo(Map.of("quoteId", quote.toString(), "agencyId", agency));
		assertThat(next(headquarters)).containsEntry("type", "quote_request_created");

		advisors.take(laura, quote);
		assertThat(next(pending)).containsEntry("type", "quote_request_taken");
		advisors.release(laura, quote);
		assertThat(next(pending)).containsEntry("type", "quote_request_created");
		quotes.cancel(buyer, quote, null);
		assertThat(next(pending)).containsEntry("type", "quote_request_cancelled");
		nothingMore(pending);
		nothingMore(otherAgency);
		nothingMore(customer);
	}

	/** HU-QUO-013: la que vence sin que nadie la tome sale de pendientes, igual que si el cliente la cancela. */
	@Test
	void anUntakenRequestThatExpiresLeavesThePendingOnes() throws Exception {
		// Suscrito antes de enviarla: el aviso de la nueva viaja por pg_notify y puede llegar tarde
		BlockingQueue<Map<String, Object>> pending = subscribe(connectAs(advisor(agency), "sales_advisor"), REQUESTS);
		settle();
		UUID quote = request();
		assertThat(next(pending)).containsEntry("type", "quote_request_created");
		BlockingQueue<Map<String, Object>> customer = subscribe(connectAs(buyer, "customer"), "/topic/quotes/" + quote);
		settle();

		jdbc.update("update quotes.quote set review_expires_at = ? where quote_id = ?",
				Timestamp.from(clock.instant().minusSeconds(1)), quote);
		deadlines.run();

		Map<String, Object> cancelled = next(pending);
		assertThat(cancelled).containsEntry("type", "quote_request_cancelled");
		assertThat(data(cancelled)).containsEntry("quoteId", quote.toString());
		assertThat(next(customer, "quote_status_changed")).containsEntry("type", "quote_status_changed");
	}

	/** HU-QUO-005: la que vuelve al carrito sin que nadie la tome también sale de pendientes. */
	@Test
	void anUntakenRequestThatGoesBackToTheCartLeavesThePendingOnes() throws Exception {
		BlockingQueue<Map<String, Object>> pending = subscribe(connectAs(advisor(agency), "sales_advisor"), REQUESTS);
		settle();
		UUID quote = request();
		assertThat(next(pending)).containsEntry("type", "quote_request_created");
		BlockingQueue<Map<String, Object>> customer = subscribe(connectAs(buyer, "customer"), "/topic/quotes/" + quote);
		settle();

		carts.returnQuote(buyer, quote);

		Map<String, Object> gone = next(pending);
		assertThat(gone).containsEntry("type", "quote_request_cancelled");
		assertThat(data(gone)).containsEntry("quoteId", quote.toString());
		assertThat(next(customer, "quote_status_changed")).containsEntry("type", "quote_status_changed");
	}

	@Test
	void theCustomerAndTheAdvisorSeeTheQuoteChange() throws Exception {
		UUID quote = request();
		BlockingQueue<Map<String, Object>> customer = subscribe(connectAs(buyer, "customer"), "/topic/quotes/" + quote);
		settle();

		QuoteView taken = advisors.take(laura, quote);
		Map<String, Object> message = next(customer, "quote_status_changed");
		assertThat(message).containsEntry("type", "quote_status_changed");
		assertThat(data(message)).isEqualTo(
				Map.of("quoteId", quote.toString(), "version", (int) taken.quote().version()));

		BlockingQueue<Map<String, Object>> advisor = subscribe(connectAs(laura, "sales_advisor"), "/topic/quotes/" + quote);
		settle();
		long itemId = taken.quote().items().getFirst().quoteItemId();
		advisors.price(laura, quote, "\"" + taken.quote().version() + "\"",
				List.of(new PriceLine(itemId, new BigDecimal("45000"))));
		assertThat(next(customer, "quote_status_changed")).containsEntry("type", "quote_status_changed");
		assertThat(next(advisor, "quote_status_changed")).containsEntry("type", "quote_status_changed");

		quotes.cancel(buyer, quote, null);
		assertThat(next(advisor, "quote_status_changed")).containsEntry("type", "quote_status_changed");
	}

	@Test
	void theAdvisorSeesTheOrderAndTheCustomerTheConfirmedAddressWithoutTouchingThePendingOnes() throws Exception {
		UUID quote = request();
		QuoteView taken = advisors.take(laura, quote);
		long itemId = taken.quote().items().getFirst().quoteItemId();
		advisors.price(laura, quote, "\"" + taken.quote().version() + "\"",
				List.of(new PriceLine(itemId, new BigDecimal("45000"))));
		BlockingQueue<Map<String, Object>> advisor = subscribe(connectAs(laura, "sales_advisor"), "/topic/quotes/" + quote);
		BlockingQueue<Map<String, Object>> customer = subscribe(connectAs(buyer, "customer"), "/topic/quotes/" + quote);
		BlockingQueue<Map<String, Object>> pending = subscribe(connectAs(advisor(agency), "sales_advisor"), REQUESTS);
		settle();

		int town = jdbc.queryForObject("""
				insert into locations.agency_coverage (agency_id, municipality_id)
				select ?, municipality_id from locations.municipality m
				where not exists (select 1 from locations.agency_coverage c where c.municipality_id = m.municipality_id)
				order by random() limit 1
				returning municipality_id""", Integer.class, agency);
		UUID order = orders.confirm(buyer, quote,
				new MyOrders.Confirmation("bank_transfer", true, "Carrera 9 # 10-11", town, null))
			.order()
			.orderId();
		assertThat(next(advisor, "quote_status_changed")).containsEntry("type", "quote_status_changed");
		assertThat(next(customer, "quote_status_changed")).containsEntry("type", "quote_status_changed");

		QuoteView confirmed = orders.confirmDelivery(laura, order).quote();
		Map<String, Object> message = next(customer);
		assertThat(message).containsEntry("type", "quote_status_changed");
		assertThat(data(message)).containsEntry("version", (int) confirmed.quote().version());
		nothingMore(pending);
	}

	/** El siguiente de ese tipo; los demás se saltan. */
	private static Map<String, Object> next(BlockingQueue<Map<String, Object>> received, String type)
			throws InterruptedException {
		while (true) {
			Map<String, Object> message = next(received);
			if (type.equals(message.get("type"))) {
				return message;
			}
		}
	}

	/** HU-QUO-008: el mensaje llega completo a la otra persona, y quien escribió ve cuándo lo leyeron. */
	@Test
	void theOtherPersonGetsTheMessageAndTheWriterSeesItRead() throws Exception {
		UUID quote = request();
		BlockingQueue<Map<String, Object>> customer = subscribe(connectAs(buyer, "customer"), "/topic/quotes/" + quote);
		settle();
		advisors.take(laura, quote);
		Map<String, Object> taken = next(customer, "quote_message_created");
		assertThat(data(taken)).containsEntry("senderType", "system").containsEntry("body", "Un asesor tomó la solicitud.");
		BlockingQueue<Map<String, Object>> advisor = subscribe(connectAs(laura, "sales_advisor"), "/topic/quotes/" + quote);
		settle();

		var sent = chat.send(laura, false, quote, "Hola, ya te envío los precios.", null);

		Map<String, Object> message = next(customer, "quote_message_created");
		assertThat(data(message)).containsEntry("quoteId", quote.toString())
			.containsEntry("messageId", sent.messageId().toString())
			.containsEntry("senderType", "advisor")
			.containsEntry("body", "Hola, ya te envío los precios.")
			.containsEntry("readAt", null)
			.containsKey("createdAt");
		chat.markRead(buyer, true, quote);
		Map<String, Object> read = next(advisor, "quote_messages_read");
		assertThat(data(read)).containsEntry("quoteId", quote.toString())
			.containsEntry("readerType", "customer")
			.containsKey("readAt");
	}

	@Test
	void nobodyElseWatches() throws Exception {
		UUID quote = request();
		UUID other = advisor(newAgency());
		StompSession otherAdvisor = connectAs(other, "sales_advisor");
		BlockingQueue<Map<String, Object>> advisorErrors = subscribe(otherAdvisor, "/user/queue/errors");
		StompSession stranger = connectAs(shopper(), "customer");
		BlockingQueue<Map<String, Object>> strangerErrors = subscribe(stranger, "/user/queue/errors");
		StompSession colleague = connectAs(advisor(agency), "sales_advisor");
		BlockingQueue<Map<String, Object>> colleagueErrors = subscribe(colleague, "/user/queue/errors");
		settle();

		subscribe(otherAdvisor, "/topic/quotes/" + quote);
		subscribe(stranger, "/topic/quotes/" + quote);
		subscribe(colleague, "/topic/quotes/" + quote);

		assertThat(next(advisorErrors)).containsEntry("type", "subscription_denied");
		assertThat(data(next(strangerErrors))).containsEntry("destination", "/topic/quotes/" + quote);
		assertThat(data(next(colleagueErrors))).containsEntry("destination", "/topic/quotes/" + quote);
	}

}
