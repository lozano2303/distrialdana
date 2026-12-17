package co.distrialdana.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.quotes.OrderDeliveryConfirmed;
import co.distrialdana.quotes.OrderPaid;
import co.distrialdana.quotes.OrderPlaced;
import co.distrialdana.quotes.QuoteCancelled;
import co.distrialdana.quotes.QuoteReturnedToCart;
import co.distrialdana.quotes.QuotePriced;
import co.distrialdana.quotes.QuoteReleased;
import co.distrialdana.quotes.QuoteRequested;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

/**
 * HU-QUO-002 y HU-QUO-003: a los asesores de la agencia, y a los que no tienen agencia, les llega la solicitud nueva; al
 * cliente, los precios; y al asesor que la tomó, que el cliente la canceló (12-ux-ui/quote-pricing.md#avisos).
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class QuotesNoticesTests {

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private ApplicationEventPublisher events;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
	}

	private UUID staff(String role, Integer agencyId) {
		UUID id = tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.INTERNAL,
				"aviso-cotizacion-" + UUID.randomUUID() + "@example.com")).getId());
		jdbc.update("insert into security.user_role (app_user_id, role_id) select ?, role_id from security.role where code = ?",
				id, role);
		if (agencyId != null) {
			jdbc.update("insert into locations.agency_staff (app_user_id, agency_id) values (?, ?)", id, agencyId);
		}
		return id;
	}

	private int agency() {
		return jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id)
				values (?, (select min(municipality_id) from locations.municipality)) returning agency_id""", Integer.class,
				"Agencia Ficticia " + UUID.randomUUID());
	}

	private List<Map<String, Object>> notices(UUID userId) {
		return notices(userId, "quote_requested");
	}

	private List<Map<String, Object>> notices(UUID userId, String type) {
		return jdbc.queryForList("""
				select n.body, n.link_path from notifications.notification n
				join notifications.notification_type t using (notification_type_id)
				where n.recipient_app_user_id = ? and t.code = ?""", userId, type);
	}

	@Test
	void theAdvisorsOfTheAgencyHearAboutANewRequestOnlyOnce() {
		int agency = agency();
		UUID mine = staff("sales_advisor", agency);
		UUID headquarters = staff("sales_advisor", null);
		UUID otherAgency = staff("sales_advisor", agency());
		UUID admin = staff("admin", null);
		QuoteRequested event = new QuoteRequested(UUID.randomUUID(), UUID.randomUUID(), "COT-2026-000124", agency,
				"Tienda de Ejemplo", 3);

		tx.executeWithoutResult(t -> events.publishEvent(event));
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(notices(mine)).hasSize(1);
			assertThat(notices(headquarters)).hasSize(1);
		});
		// El Outbox puede entregarlo otra vez
		tx.executeWithoutResult(t -> events.publishEvent(event));
		UUID another = UUID.randomUUID();
		UUID secondQuote = UUID.randomUUID();
		tx.executeWithoutResult(t -> events.publishEvent(
				new QuoteRequested(another, secondQuote, "COT-2026-000125", agency, "Tienda de Ejemplo", 1)));
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(notices(mine)).hasSize(2));

		assertThat(notices(mine)).extracting(notice -> notice.get("body"))
			.containsExactlyInAnyOrder("Hay una solicitud nueva: COT-2026-000124 de Tienda de Ejemplo, 3 cajas.",
					"Hay una solicitud nueva: COT-2026-000125 de Tienda de Ejemplo, 1 caja.");
		assertThat(notices(mine)).extracting(notice -> notice.get("link_path"))
			.containsExactlyInAnyOrder("/panel/cotizaciones/" + event.quoteId(), "/panel/cotizaciones/" + secondQuote);
		assertThat(notices(otherAgency)).isEmpty();
		assertThat(notices(admin)).isEmpty();
	}

	@Test
	void aReleasedRequestIsAnnouncedAgainToTheOthers() {
		int agency = agency();
		UUID releasedBy = staff("sales_advisor", agency);
		UUID colleague = staff("sales_advisor", agency);
		UUID quoteId = UUID.randomUUID();

		tx.executeWithoutResult(t -> events.publishEvent(new QuoteReleased(UUID.randomUUID(), quoteId,
				"COT-2026-000130", agency, "Tienda de Ejemplo", 2, releasedBy)));

		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(notices(colleague)).hasSize(1));
		assertThat(notices(colleague).getFirst().get("body"))
			.isEqualTo("Hay una solicitud nueva: COT-2026-000130 de Tienda de Ejemplo, 2 cajas.");
		assertThat(notices(colleague).getFirst().get("link_path")).isEqualTo("/panel/cotizaciones/" + quoteId);
		assertThat(notices(releasedBy)).isEmpty();
	}

	@Test
	void theCustomerHearsThatTheQuoteHasPrices() {
		UUID customer = UUID.randomUUID();
		UUID quoteId = UUID.randomUUID();
		QuotePriced event = new QuotePriced(UUID.randomUUID(), quoteId, "COT-2026-000131", customer,
				new BigDecimal("152320.00"));

		tx.executeWithoutResult(t -> events.publishEvent(event));
		tx.executeWithoutResult(t -> events.publishEvent(event));

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(notices(customer, "quote_priced")).hasSize(1));
		assertThat(notices(customer, "quote_priced").getFirst()).containsEntry("body",
				"Tu cotización COT-2026-000131 ya tiene precios: $ 152.320.")
			.containsEntry("link_path", "/cotizaciones/" + quoteId);
	}

	@Test
	void theAdvisorWhoTookItHearsThatTheCustomerCancelled() {
		UUID advisor = staff("sales_advisor", agency());
		UUID quoteId = UUID.randomUUID();

		tx.executeWithoutResult(t -> events.publishEvent(
				new QuoteCancelled(UUID.randomUUID(), quoteId, "COT-2026-000132", "Tienda de Ejemplo", advisor,
						UUID.randomUUID(), UUID.randomUUID(), null, null)));
		tx.executeWithoutResult(t -> events.publishEvent(
				new QuoteCancelled(UUID.randomUUID(), UUID.randomUUID(), "COT-2026-000133", "Tienda de Ejemplo", null,
						UUID.randomUUID(), UUID.randomUUID(), null, null)));

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(notices(advisor, "quote_cancelled")).hasSize(1));
		assertThat(notices(advisor, "quote_cancelled").getFirst())
			.containsEntry("body", "Tienda de Ejemplo canceló la cotización COT-2026-000132.")
			.containsEntry("link_path", "/panel/cotizaciones/" + quoteId);
	}

	/** HU-QUO-005: si nadie la había tomado, no hay a quién avisarle. */
	@Test
	void theAdvisorWhoTookItHearsThatItWentBackToTheCart() {
		UUID advisor = staff("sales_advisor", agency());
		UUID quoteId = UUID.randomUUID();
		QuoteReturnedToCart event = new QuoteReturnedToCart(UUID.randomUUID(), quoteId, "COT-2026-000134",
				"Tienda de Ejemplo", advisor);

		tx.executeWithoutResult(t -> events.publishEvent(event));
		tx.executeWithoutResult(t -> events.publishEvent(event));
		tx.executeWithoutResult(t -> events.publishEvent(new QuoteReturnedToCart(UUID.randomUUID(), UUID.randomUUID(),
				"COT-2026-000135", "Tienda de Ejemplo", null)));

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(notices(advisor, "quote_returned_to_cart")).hasSize(1));
		assertThat(notices(advisor, "quote_returned_to_cart").getFirst())
			.containsEntry("body",
					"COT-2026-000134 de Tienda de Ejemplo volvió al carrito: el cliente va a ajustar las cantidades.")
			.containsEntry("link_path", "/panel/cotizaciones/" + quoteId);
	}

	@Test
	void theAdvisorHearsAboutTheOrderOnceWithHowItIsPaid() {
		UUID advisor = staff("sales_advisor", agency());
		UUID cash = UUID.randomUUID();
		OrderPlaced event = new OrderPlaced(UUID.randomUUID(), UUID.randomUUID(), "PED-2026-000045", cash, advisor,
				"Tienda de Ejemplo", new BigDecimal("152320.00"), "cash_on_delivery");

		tx.executeWithoutResult(t -> events.publishEvent(event));
		tx.executeWithoutResult(t -> events.publishEvent(event));
		tx.executeWithoutResult(t -> events.publishEvent(new OrderPlaced(UUID.randomUUID(), UUID.randomUUID(),
				"PED-2026-000046", UUID.randomUUID(), advisor, "Tienda de Ejemplo", new BigDecimal("50000.00"),
				"bank_transfer")));

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(notices(advisor, "order_placed")).hasSize(2));
		assertThat(notices(advisor, "order_placed")).extracting(notice -> notice.get("body"))
			.containsExactlyInAnyOrder("Tienda de Ejemplo confirmó el pedido PED-2026-000045 por $ 152.320, contra entrega.",
					"Tienda de Ejemplo confirmó el pedido PED-2026-000046 por $ 50.000, pago pendiente.");
		assertThat(notices(advisor, "order_placed")).extracting(notice -> notice.get("link_path"))
			.contains("/panel/cotizaciones/" + cash);
	}

	@Test
	void theAdvisorAndTheCustomerHearOnceThatThePaymentWasApproved() {
		UUID advisor = staff("sales_advisor", agency());
		UUID customer = UUID.randomUUID();
		UUID quoteId = UUID.randomUUID();
		UUID orderId = UUID.randomUUID();
		OrderPaid event = new OrderPaid(UUID.randomUUID(), orderId, "PED-2026-000048", quoteId, advisor, customer,
				"Tienda de Ejemplo");

		tx.executeWithoutResult(t -> events.publishEvent(event));
		tx.executeWithoutResult(t -> events.publishEvent(event));

		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(notices(advisor, "order_paid")).hasSize(1);
			assertThat(notices(customer, "order_payment_received")).hasSize(1);
		});
		assertThat(notices(advisor, "order_paid").getFirst())
			.containsEntry("body", "Tienda de Ejemplo pagó el pedido PED-2026-000048.")
			.containsEntry("link_path", "/panel/cotizaciones/" + quoteId);
		assertThat(notices(customer, "order_payment_received").getFirst())
			.containsEntry("body", "Recibimos tu pago del pedido PED-2026-000048.")
			.containsEntry("link_path", "/pedidos/" + orderId);
	}

	@Test
	void theCustomerHearsThatTheAddressWasConfirmed() {
		UUID customer = UUID.randomUUID();
		UUID orderId = UUID.randomUUID();

		tx.executeWithoutResult(t -> events.publishEvent(
				new OrderDeliveryConfirmed(UUID.randomUUID(), orderId, "PED-2026-000047", customer, "Laura")));

		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(notices(customer, "order_delivery_confirmed")).hasSize(1));
		assertThat(notices(customer, "order_delivery_confirmed").getFirst())
			.containsEntry("body", "Laura confirmó la dirección de entrega de tu pedido PED-2026-000047.")
			.containsEntry("link_path", "/pedidos/" + orderId);
	}

}
