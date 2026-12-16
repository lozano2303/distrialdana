package co.distrialdana.notifications.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import co.distrialdana.locations.AgencyStaff;
import co.distrialdana.notifications.Notifications;
import co.distrialdana.notifications.Notifications.Notice;
import co.distrialdana.quotes.OrderDeliveryConfirmed;
import co.distrialdana.quotes.OrderPaid;
import co.distrialdana.quotes.OrderPlaced;
import co.distrialdana.quotes.QuoteCancelled;
import co.distrialdana.quotes.QuotePriced;
import co.distrialdana.quotes.QuoteReleased;
import co.distrialdana.quotes.QuoteRequested;
import co.distrialdana.security.Accounts;

/**
 * Los avisos de las cotizaciones (12-ux-ui/quote-request.md, quote-pricing.md#avisos y quote-confirm.md#avisos). La
 * solicitud nueva, o la que vuelve a pendientes, les llega a los asesores de la agencia y a los que no tienen agencia
 * (Q-054). Los precios, al cliente; que el cliente canceló o confirmó el pedido, al asesor que la había tomado; y que
 * el asesor confirmó la otra dirección, al cliente.
 */
@Component
class QuotesNotices {

	private static final Set<String> ADVISORS = Set.of("sales_advisor");

	private static final String SOURCE = "quotes";

	private final Notifications notifications;

	private final Accounts accounts;

	private final AgencyStaff agencyStaff;

	QuotesNotices(Notifications notifications, Accounts accounts, AgencyStaff agencyStaff) {
		this.notifications = notifications;
		this.accounts = accounts;
		this.agencyStaff = agencyStaff;
	}

	@ApplicationModuleListener
	void on(QuoteRequested event) {
		announce(event.eventId(), event.quoteId(), event.quoteNumber(), event.agencyId(), event.businessName(),
				event.totalBoxes(), null);
	}

	/** A todos menos a quien la soltó. */
	@ApplicationModuleListener
	void on(QuoteReleased event) {
		announce(event.eventId(), event.quoteId(), event.quoteNumber(), event.agencyId(), event.businessName(),
				event.totalBoxes(), event.releasedBy());
	}

	@ApplicationModuleListener
	void on(QuotePriced event) {
		notifications.send(new Notice("quote_priced", event.customerUserId(),
				Map.of("quoteNumber", event.quoteNumber(), "total", pesos(event.totalAmount())),
				"/cotizaciones/" + event.quoteId(), SOURCE, event.quoteId().toString(), event.eventId()));
	}

	@ApplicationModuleListener
	void on(QuoteCancelled event) {
		if (event.advisorId() == null) {
			return;
		}
		notifications.send(new Notice("quote_cancelled", event.advisorId(),
				Map.of("quoteNumber", event.quoteNumber(), "businessName", event.businessName()),
				panel(event.quoteId()), SOURCE, event.quoteId().toString(), event.eventId()));
	}

	@ApplicationModuleListener
	void on(OrderPlaced event) {
		if (event.advisorId() == null) {
			return;
		}
		String payment = "cash_on_delivery".equals(event.paymentMethod()) ? "contra entrega" : "pago pendiente";
		notifications.send(new Notice("order_placed", event.advisorId(),
				Map.of("businessName", event.businessName(), "orderNumber", event.orderNumber(), "total",
						pesos(event.totalAmount()), "payment", payment),
				panel(event.quoteId()), SOURCE, event.orderId().toString(), event.eventId()));
	}

	/** Al asesor que la cotizó y al cliente; un pago rechazado no avisa. */
	@ApplicationModuleListener
	void on(OrderPaid event) {
		if (event.advisorId() != null) {
			notifications.send(new Notice("order_paid", event.advisorId(),
					Map.of("businessName", event.businessName(), "orderNumber", event.orderNumber()),
					panel(event.quoteId()), SOURCE, event.orderId().toString(), event.eventId()));
		}
		notifications.send(new Notice("order_payment_received", event.customerUserId(),
				Map.of("orderNumber", event.orderNumber()), "/pedidos/" + event.orderId(), SOURCE,
				event.orderId().toString(), event.eventId()));
	}

	@ApplicationModuleListener
	void on(OrderDeliveryConfirmed event) {
		notifications.send(new Notice("order_delivery_confirmed", event.customerUserId(),
				Map.of("advisorName", event.advisorName(), "orderNumber", event.orderNumber()),
				"/pedidos/" + event.orderId(), SOURCE, event.orderId().toString(), event.eventId()));
	}

	private void announce(UUID eventId, UUID quoteId, String quoteNumber, int agencyId, String businessName,
			int totalBoxes, UUID except) {
		Set<UUID> advisors = accounts.staffWithAnyRole(ADVISORS);
		Map<UUID, Integer> assigned = agencyStaff.agencyOf(advisors);
		String boxes = totalBoxes == 1 ? "1 caja" : totalBoxes + " cajas";
		advisors.stream()
			.filter(advisor -> !advisor.equals(except))
			.filter(advisor -> assigned.getOrDefault(advisor, agencyId) == agencyId)
			.forEach(advisor -> notifications.send(new Notice("quote_requested", advisor,
					Map.of("quoteNumber", quoteNumber, "businessName", businessName, "boxes", boxes), panel(quoteId),
					SOURCE, quoteId.toString(), eventId)));
	}

	private static String panel(UUID quoteId) {
		return "/panel/cotizaciones/" + quoteId;
	}

	/** Como se escribe la plata en Colombia: $ 152.320, sin centavos. */
	static String pesos(BigDecimal amount) {
		DecimalFormatSymbols symbols = new DecimalFormatSymbols();
		symbols.setGroupingSeparator('.');
		return "$ " + new DecimalFormat("#,##0", symbols).format(amount.setScale(0, RoundingMode.HALF_UP));
	}

}
