package co.distrialdana.quotes.api;

import static co.distrialdana.realtime.StompTestClient.settle;
import static co.distrialdana.realtime.StompTestClient.subscribe;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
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
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.catalog.application.CartReservations;
import co.distrialdana.quotes.application.CartView;
import co.distrialdana.quotes.application.MyCart;
import co.distrialdana.quotes.application.MyQuotes;
import co.distrialdana.realtime.RealtimeSignals;
import co.distrialdana.realtime.StompTestClient;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import co.distrialdana.platform.ApiException;

/**
 * Lo que se ve cambiar sin recargar (12-ux-ui/cart.md#en-vivo): las cajas de una presentación en una agencia y el
 * carrito en otra pestaña. Los cambios pasan por el carrito de verdad y llegan por STOMP. Todos los datos son ficticios.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "spring.flyway.enabled=true")
@ActiveProfiles("realtime")
class LiveCartTests {

	private static final int NORTH = 1;

	private static final int SOUTH = 2;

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
	private CartReservations reservations;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private MutableClock clock;

	private StompTestClient client;

	private UUID oats;

	/** Compra y mira en el norte. */
	private Shopper buyer;

	private record Shopper(UUID userId, List<UUID> branches) {
	}

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		client = new StompTestClient(port);
		await().atMost(Duration.ofSeconds(WAIT_SECONDS))
			.until(() -> jdbc.queryForObject(
					"select count(*) from pg_stat_activity where query ilike 'LISTEN " + RealtimeSignals.CHANNEL + "%'",
					Integer.class) > 0);
		oats = presentation(10, 4);
		buyer = shopper(NORTH, SOUTH);
	}

	@AfterEach
	void tearDown() {
		client.close();
	}

	private UUID presentation(int north, int south) {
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
		jdbc.update("""
				insert into catalog.presentation_stock (presentation_id, agency_id, boxes_in_stock)
				values (?, ?, ?), (?, ?, ?)""", presentation, NORTH, north, presentation, SOUTH, south);
		return presentation;
	}

	private Shopper shopper(int... agencies) {
		UUID owner = UUID.randomUUID();
		testSessions.issue(owner, List.of("customer"), clock.instant());
		UUID registration = jdbc.queryForObject("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name, business_name,
				  phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', ?, 'Comercializadora de Ejemplo', 'Tienda de Ejemplo', '3000000000',
				  'tienda@example.com', 'approved', ?, ?)
				returning business_registration_id""", UUID.class, owner,
				"7" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L) + "-1", UUID.randomUUID(),
				Timestamp.from(clock.instant()));
		List<UUID> branches = Arrays.stream(agencies).mapToObj(agency -> {
			UUID customer = jdbc.queryForObject("""
					insert into customers.customer (erp_code, business_name, agency_id) values (?, 'Tienda de Ejemplo', ?)
					returning customer_id""", UUID.class, "C-" + UUID.randomUUID().toString().substring(0, 8), agency);
			jdbc.update("""
					insert into customers.business_registration_branch (business_registration_id, address, municipality_id,
					  customer_id) values (?, ?, (select min(municipality_id) from locations.municipality), ?)""",
					registration, "Calle 1 # 2-" + agency, customer);
			return customer;
		}).toList();
		return new Shopper(owner, branches);
	}

	private StompSession connectAs(UUID userId, String role) throws Exception {
		return client.connect(testSessions.issue(userId, List.of(role), clock.instant()));
	}

	private StompSession connectAs(Shopper shopper) throws Exception {
		return connectAs(shopper.userId(), "customer");
	}

	private static String stockOf(int agency, UUID presentation) {
		return "/topic/catalog/agencies/" + agency + "/presentations/" + presentation + "/stock";
	}

	private String tag(Shopper shopper) {
		return "\"" + carts.see(shopper.userId()).version() + "\"";
	}

	private CartView choose(Shopper shopper, int branch) {
		return carts.chooseBranch(shopper.userId(), tag(shopper), shopper.branches().get(branch));
	}

	private CartView put(Shopper shopper, UUID presentation, int boxes) {
		return carts.putItem(shopper.userId(), tag(shopper), presentation, boxes);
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

	// ------------------------------------------------------------------ las cajas

	@Test
	void whoeverLooksAtThatAgencySeesTheNewNumber() throws Exception {
		choose(buyer, 0);
		Shopper other = shopper(NORTH, SOUTH);
		StompSession session = connectAs(other);
		BlockingQueue<Map<String, Object>> north = subscribe(session, stockOf(NORTH, oats));
		BlockingQueue<Map<String, Object>> south = subscribe(session, stockOf(SOUTH, oats));
		settle();

		put(buyer, oats, 3);

		Map<String, Object> message = next(north);
		assertThat(message).containsEntry("type", "stock_changed").containsKey("occurredAt");
		assertThat(data(message)).isEqualTo(
				Map.of("agencyId", NORTH, "presentationId", oats.toString(), "availableBoxes", 7));
		nothingMore(south);

		carts.removeItem(buyer.userId(), tag(buyer), oats);
		assertThat(data(next(north))).containsEntry("availableBoxes", 10);
		nothingMore(north);
	}

	/** Enviar no cambia las cajas disponibles, porque ya estaban apartadas. Cancelar sí (12-ux-ui/quote-request.md). */
	@Test
	void sendingTellsNobodyAndCancellingGivesTheBoxesBack() throws Exception {
		choose(buyer, 0);
		put(buyer, oats, 3);
		BlockingQueue<Map<String, Object>> north = subscribe(connectAs(shopper(NORTH)), stockOf(NORTH, oats));
		BlockingQueue<Map<String, Object>> otherTab = subscribe(connectAs(buyer), "/user/queue/cart");
		settle();

		UUID quote = carts.submit(buyer.userId(), tag(buyer)).quote().quoteId();
		assertThat(data(next(otherTab))).isEqualTo(Map.of("version", (int) carts.see(buyer.userId()).version()));
		nothingMore(north);

		quotes.cancel(buyer.userId(), quote, null);
		assertThat(data(next(north))).containsEntry("availableBoxes", 10);
	}

	@Test
	void changingAgencyTellsBoth() throws Exception {
		choose(buyer, 0);
		put(buyer, oats, 3);
		StompSession session = connectAs(shopper(NORTH, SOUTH));
		BlockingQueue<Map<String, Object>> north = subscribe(session, stockOf(NORTH, oats));
		BlockingQueue<Map<String, Object>> south = subscribe(session, stockOf(SOUTH, oats));
		settle();

		choose(buyer, 1);

		assertThat(data(next(north))).containsEntry("availableBoxes", 10);
		assertThat(data(next(south))).containsEntry("availableBoxes", 1);
	}

	@Test
	void renewingWithoutChangingBoxesTellsNobody() throws Exception {
		UUID soap = presentation(5, 5);
		choose(buyer, 0);
		put(buyer, oats, 3);
		StompSession session = connectAs(shopper(NORTH));
		BlockingQueue<Map<String, Object>> watchingOats = subscribe(session, stockOf(NORTH, oats));
		BlockingQueue<Map<String, Object>> watchingSoap = subscribe(session, stockOf(NORTH, soap));
		settle();

		// Renueva las avenas, pero solo cambia el jabón
		put(buyer, soap, 1);

		assertThat(data(next(watchingSoap))).containsEntry("availableBoxes", 4);
		nothingMore(watchingOats);
	}

	@Test
	void aRejectedChangeTellsNobody() throws Exception {
		choose(buyer, 0);
		BlockingQueue<Map<String, Object>> watching = subscribe(connectAs(shopper(NORTH)), stockOf(NORTH, oats));
		settle();

		String tag = tag(buyer);
		assertThatThrownBy(() -> carts.putItem(buyer.userId(), tag, oats, 11))
			.isInstanceOf(ApiException.class);

		nothingMore(watching);
	}

	@Test
	void whenTheWorkerDeletesWhatExpiredTheBoxesComeBack() throws Exception {
		choose(buyer, 0);
		put(buyer, oats, 10);
		// Quien mira renueva su token: se conecta después de que venció la reserva
		clock.advance(Duration.ofMinutes(5).plusSeconds(1));
		BlockingQueue<Map<String, Object>> watching = subscribe(connectAs(shopper(NORTH)), stockOf(NORTH, oats));
		settle();

		while (reservations.deleteExpired() > 0) {
			// Hasta que no quede ninguna
		}

		assertThat(data(next(watching))).containsEntry("availableBoxes", 10);
	}

	/** Si el dueño vacía su carrito vencido, el worker ya no encuentra nada que avisar. */
	@Test
	void emptyingAnExpiredCartAlsoTellsTheBoxesCameBack() throws Exception {
		choose(buyer, 0);
		put(buyer, oats, 10);
		clock.advance(Duration.ofMinutes(5).plusSeconds(1));
		BlockingQueue<Map<String, Object>> watching = subscribe(connectAs(shopper(NORTH)), stockOf(NORTH, oats));
		settle();

		carts.clear(buyer.userId(), tag(buyer));

		assertThat(data(next(watching))).containsEntry("availableBoxes", 10);
	}

	/** Con varios cambios seguidos, lo último que llega es lo que hay: nadie se queda con un número viejo. */
	@Test
	void theLastMessageIsTheLastNumber() throws Exception {
		choose(buyer, 0);
		BlockingQueue<Map<String, Object>> watching = subscribe(connectAs(shopper(NORTH)), stockOf(NORTH, oats));
		settle();

		for (int i = 0; i < 20; i++) {
			int boxes = i % 2 + 1;
			tx.executeWithoutResult(t -> put(buyer, oats, boxes));
		}
		tx.executeWithoutResult(t -> put(buyer, oats, 5));

		int last = -1;
		Map<String, Object> message;
		while ((message = watching.poll(2, TimeUnit.SECONDS)) != null) {
			last = (int) data(message).get("availableBoxes");
		}
		assertThat(last).isEqualTo(5);
	}

	// ------------------------------------------------------------------ quién puede mirar

	@Test
	void aCustomerOnlyWatchesTheAgenciesThatServeThem() throws Exception {
		Shopper northOnly = shopper(NORTH);
		StompSession session = connectAs(northOnly);
		BlockingQueue<Map<String, Object>> errors = subscribe(session, "/user/queue/errors");
		settle();

		BlockingQueue<Map<String, Object>> south = subscribe(session, stockOf(SOUTH, oats));

		Map<String, Object> error = next(errors);
		assertThat(error).containsEntry("type", "subscription_denied");
		assertThat(data(error)).containsEntry("destination", stockOf(SOUTH, oats));
		choose(buyer, 1);
		put(buyer, oats, 1);
		nothingMore(south);
		assertThat(session.isConnected()).isTrue();
	}

	/** El intermediario entiende comodines: con uno, se vería el stock de todas las presentaciones o agencias. */
	@Test
	void nobodyWatchesWithWildcards() throws Exception {
		StompSession session = connectAs(UUID.randomUUID(), "admin");
		BlockingQueue<Map<String, Object>> errors = subscribe(session, "/user/queue/errors");
		settle();

		List<String> wildcards = List.of("/topic/catalog/agencies/1/presentations/*/stock",
				"/topic/catalog/agencies/*/presentations/" + oats + "/stock", "/topic/**",
				"/topic/catalog/agencies/1/presentations/{id}/stock");
		for (String wildcard : wildcards) {
			subscribe(session, wildcard);
			assertThat(data(next(errors))).containsEntry("destination", wildcard);
		}
	}

	@Test
	void theStaffWatchesAnyAgency() throws Exception {
		choose(buyer, 1);
		BlockingQueue<Map<String, Object>> watching = subscribe(connectAs(UUID.randomUUID(), "sales_advisor"),
				stockOf(SOUTH, oats));
		settle();

		put(buyer, oats, 1);

		assertThat(data(next(watching))).containsEntry("availableBoxes", 3);
	}

	@Test
	void aConnectionHasATopOfSubscriptions() throws Exception {
		StompSession session = connectAs(UUID.randomUUID(), "admin");
		BlockingQueue<Map<String, Object>> errors = subscribe(session, "/user/queue/errors");
		Map<String, StompSession.Subscription> open = new LinkedHashMap<>();
		BlockingQueue<Map<String, Object>> ignored = new LinkedBlockingQueue<>();
		for (int i = 0; i < 119; i++) {
			String destination = stockOf(NORTH, UUID.randomUUID());
			open.put(destination, session.subscribe(destination, StompTestClient.into(ignored)));
		}
		nothingMore(errors);

		BlockingQueue<Map<String, Object>> tooMany = subscribe(session, stockOf(NORTH, oats));
		assertThat(next(errors)).containsEntry("type", "subscription_denied");

		// Al soltar una, cabe otra
		open.values().iterator().next().unsubscribe();
		BlockingQueue<Map<String, Object>> fits = subscribe(session, stockOf(NORTH, oats));
		settle();
		choose(buyer, 0);
		put(buyer, oats, 1);
		assertThat(data(next(fits))).containsEntry("availableBoxes", 9);
		assertThat(tooMany).isEmpty();
		nothingMore(errors);
	}

	// ------------------------------------------------------------------ el carrito en otra pestaña

	@Test
	void everySavedChangeReachesTheOtherTabsOfItsOwner() throws Exception {
		BlockingQueue<Map<String, Object>> oneTab = subscribe(connectAs(buyer), "/user/queue/cart");
		BlockingQueue<Map<String, Object>> otherTab = subscribe(connectAs(buyer), "/user/queue/cart");
		BlockingQueue<Map<String, Object>> somebodyElse = subscribe(connectAs(shopper(NORTH)), "/user/queue/cart");
		settle();

		CartView changed = choose(buyer, 0);

		for (BlockingQueue<Map<String, Object>> tab : Set.of(oneTab, otherTab)) {
			Map<String, Object> message = next(tab);
			assertThat(message).containsEntry("type", "cart_changed");
			assertThat(data(message)).isEqualTo(Map.of("version", (int) changed.version()));
		}
		assertThat(changed.version()).isEqualTo(carts.see(buyer.userId()).version());
		nothingMore(somebodyElse);
	}

}
