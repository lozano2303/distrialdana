package co.distrialdana.notifications.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Locale;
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
import co.distrialdana.quotes.QuoteMessagesUnread;
import co.distrialdana.quotes.QuoteReturnedToCart;
import co.distrialdana.quotes.QuoteOfferExpired;
import co.distrialdana.quotes.QuoteOfferOverdue;
import co.distrialdana.quotes.QuotePriced;
import co.distrialdana.quotes.QuoteReleased;
import co.distrialdana.quotes.QuoteRequested;
import co.distrialdana.quotes.QuoteReviewExpired;
import co.distrialdana.quotes.QuoteReviewOverdue;
import co.distrialdana.security.Accounts;

/**
 * Los avisos de las cotizaciones (12-ux-ui/quote-request.md, quote-pricing.md#avisos y quote-confirm.md#avisos). La
 * solicitud nueva, o la que vuelve a pendientes, les llega a los asesores de la agencia y a los que no tienen agencia
 * (Q-054). Los precios, al cliente; que el cliente canceló o confirmó el pedido, al asesor que la había tomado; y que
 * el asesor confirmó la otra dirección, al cliente. Los de los plazos (quote-deadlines.md#avisos): los recordatorios de
 * la solicitud, a los asesores de la agencia o a quien la tomó, y el segundo también a los administradores de la
 * agencia; los vencimientos, al cliente y al asesor; el de la cotización por vencer, al cliente.
 */
@Component
class QuotesNotices {

	private static final Set<String> ADVISORS = Set.of("sales_advisor");

	private static final Set<String> ADMINS = Set.of("admin");

	private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

	private static final Locale SPANISH = Locale.forLanguageTag("es-CO");

	private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("h:mm a", SPANISH);

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d 'de' MMMM", SPANISH);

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
		if (event.advisorReason() != null) {
			// El mismo texto con los dos motivos: no se le dice que parecía una orden falsa (HU-QUO-014)
			notifications.send(new Notice("quote_cancelled_by_advisor", event.customerUserId(),
					Map.of("quoteNumber", event.quoteNumber()), "/cotizaciones/" + event.quoteId(), SOURCE,
					event.quoteId().toString(), event.eventId()));
			return;
		}
		if (event.advisorId() == null) {
			return;
		}
		notifications.send(new Notice("quote_cancelled", event.advisorId(),
				Map.of("quoteNumber", event.quoteNumber(), "businessName", event.businessName()),
				panel(event.quoteId()), SOURCE, event.quoteId().toString(), event.eventId()));
	}

	/** HU-QUO-005: si nadie la había tomado, no hay a quién avisarle. */
	@ApplicationModuleListener
	void on(QuoteReturnedToCart event) {
		if (event.advisorId() == null) {
			return;
		}
		notifications.send(new Notice("quote_returned_to_cart", event.advisorId(),
				Map.of("quoteNumber", event.quoteNumber(), "businessName", event.businessName()),
				panel(event.quoteId()), SOURCE, event.quoteId().toString(), event.eventId()));
	}

	/** HU-QUO-008: quien no ha leído un mensaje del chat en 1 minuto. Sin el texto del mensaje. */
	@ApplicationModuleListener
	void on(QuoteMessagesUnread event) {
		notifications.send(new Notice("quote_message_received", event.recipientId(),
				Map.of("sender", event.toCustomer() ? "Tu asesor" : event.businessName(), "quoteNumber",
						event.quoteNumber()),
				event.toCustomer() ? "/cotizaciones/" + event.quoteId() : panel(event.quoteId()), SOURCE,
				event.quoteId().toString(), event.eventId()));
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

	@ApplicationModuleListener
	void on(QuoteReviewOverdue event) {
		Set<UUID> recipients = event.advisorId() == null ? ofAgency(ADVISORS, event.agencyId())
				: new HashSet<>(Set.of(event.advisorId()));
		if (event.reminder() > 1) {
			recipients.addAll(ofAgency(ADMINS, event.agencyId()));
		}
		String type = event.reminder() > 1 ? "quote_review_last_reminder" : "quote_review_reminder";
		Map<String, String> values = Map.of("quoteNumber", event.quoteNumber(), "businessName", event.businessName(),
				"expiresAt", when(event.expiresAt(), event.remindedAt()));
		recipients.forEach(recipient -> notifications.send(new Notice(type, recipient, values, panel(event.quoteId()),
				SOURCE, event.quoteId().toString(), event.eventId())));
	}

	@ApplicationModuleListener
	void on(QuoteReviewExpired event) {
		notifications.send(new Notice("quote_review_expired", event.customerUserId(),
				Map.of("quoteNumber", event.quoteNumber()), "/cotizaciones/" + event.quoteId(), SOURCE,
				event.quoteId().toString(), event.eventId()));
		if (event.advisorId() != null) {
			notifications.send(new Notice("quote_review_expired_advisor", event.advisorId(),
					Map.of("quoteNumber", event.quoteNumber(), "businessName", event.businessName()),
					panel(event.quoteId()), SOURCE, event.quoteId().toString(), event.eventId()));
		}
	}

	@ApplicationModuleListener
	void on(QuoteOfferOverdue event) {
		notifications.send(new Notice("quote_offer_reminder", event.customerUserId(),
				Map.of("quoteNumber", event.quoteNumber(), "expiresAt", when(event.expiresAt(), event.remindedAt())),
				"/cotizaciones/" + event.quoteId(), SOURCE, event.quoteId().toString(), event.eventId()));
	}

	@ApplicationModuleListener
	void on(QuoteOfferExpired event) {
		notifications.send(new Notice("quote_offer_expired", event.customerUserId(),
				Map.of("quoteNumber", event.quoteNumber()), "/cotizaciones/" + event.quoteId(), SOURCE,
				event.quoteId().toString(), event.eventId()));
		if (event.advisorId() != null) {
			notifications.send(new Notice("quote_offer_expired_advisor", event.advisorId(),
					Map.of("quoteNumber", event.quoteNumber(), "businessName", event.businessName()),
					panel(event.quoteId()), SOURCE, event.quoteId().toString(), event.eventId()));
		}
	}

	/** Los de esos roles en la agencia, más los que no tienen agencia (Q-054). */
	private Set<UUID> ofAgency(Set<String> roles, int agencyId) {
		Set<UUID> staff = accounts.staffWithAnyRole(roles);
		Map<UUID, Integer> assigned = agencyStaff.agencyOf(staff);
		Set<UUID> found = new HashSet<>();
		staff.stream().filter(user -> assigned.getOrDefault(user, agencyId) == agencyId).forEach(found::add);
		return found;
	}

	/**
	 * Cuándo vence, como se dice en Colombia: "a las 3:20 p. m." si es el mismo día del aviso, o "el 19 de diciembre a
	 * las 9:30 a. m." si no. Java separa "p." de "m." con un espacio que no se parte, distinto según la versión: queda
	 * un espacio normal.
	 */
	static String when(Instant at, Instant noticeAt) {
		ZonedDateTime local = at.atZone(COLOMBIA);
		String hour = "a las " + HOUR.format(local);
		String text = local.toLocalDate().equals(noticeAt.atZone(COLOMBIA).toLocalDate()) ? hour
				: "el " + DAY.format(local) + " " + hour;
		return text.replaceAll("\\h", " ");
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
