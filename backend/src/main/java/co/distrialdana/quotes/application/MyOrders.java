package co.distrialdana.quotes.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.quotes.domain.ChatNotes;
import co.distrialdana.quotes.domain.Delivery;
import co.distrialdana.quotes.domain.Order;
import co.distrialdana.quotes.domain.PaymentMethod;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteChange;
import co.distrialdana.quotes.domain.QuoteStatus;

/**
 * Los pedidos (HU-QUO-004, 12-ux-ui/quote-confirm.md): el cliente confirma su cotización cotizada con la forma de pago
 * y la entrega, y el asesor que la cotizó confirma la otra dirección. El pago en línea llega con su entrega.
 */
@Service
@PrimaryPort
public class MyOrders {

	/** El año del número es el de Colombia. */
	private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

	/** Quién pide ver un pedido. */
	public enum Viewer {
		CUSTOMER, ADVISOR, ADMIN
	}

	/**
	 * Lo que manda el cliente al confirmar.
	 *
	 * @param paymentMethod el código, por ejemplo cash_on_delivery
	 * @param address solo con otra dirección, igual que {@code municipalityId} y {@code note}
	 */
	public record Confirmation(String paymentMethod, boolean otherAddress, String address, Integer municipalityId,
			String note) {
	}

	private final QuoteStore quotes;

	private final OrderStore orders;

	private final QuoteViews views;

	private final Stock stock;

	private final Places places;

	private final PaymentStore payments;

	private final Advisors advisors;

	private final QuoteEvents events;

	private final QuoteWatchers watchers;

	private final Clock clock;

	private final QuoteChat chat;

	MyOrders(QuoteStore quotes, OrderStore orders, QuoteViews views, Stock stock, Places places, PaymentStore payments,
			Advisors advisors, QuoteEvents events, QuoteWatchers watchers, Clock clock, QuoteChat chat) {
		this.quotes = quotes;
		this.orders = orders;
		this.views = views;
		this.stock = stock;
		this.places = places;
		this.payments = payments;
		this.advisors = advisors;
		this.events = events;
		this.watchers = watchers;
		this.clock = clock;
		this.chat = chat;
	}

	/**
	 * Crea el pedido con los montos de la cotización, vende sus cajas y la deja en pedido, en una sola transacción. Si
	 * se confirma dos veces, la segunda ve el pedido que ya existe.
	 */
	@Transactional
	public OrderView confirm(UUID userId, UUID quoteId, Confirmation confirmation) {
		PaymentMethod method = PaymentMethod.of(confirmation.paymentMethod())
			.filter(this::isActive)
			.orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_payment_method",
					"Forma de pago no válida", "Escoge contra entrega o transferencia."));
		Quote quote = quotes.lock(userId, quoteId).orElseThrow(MyOrders::quoteNotFound);
		if (quote.status() != QuoteStatus.PRICED) {
			ApiException problem = new ApiException(HttpStatus.CONFLICT, "quote_not_priced",
					"La cotización no está cotizada", "Solo se confirma una cotización con precios.")
				.with("quoteStatus", quote.status().name().toLowerCase(Locale.ROOT));
			OrderStore.OrderRef existing = orders.ofQuotes(List.of(quoteId)).get(quoteId);
			throw existing == null ? problem : problem.with("orderId", existing.orderId().toString());
		}
		Delivery delivery = delivery(quote, confirmation);
		Instant now = clock.instant();
		Order order = orders.create(quote, userId, method, delivery, now.atZone(COLOMBIA).getYear(), now);
		quotes.markOrdered(quoteId, userId, now);
		stock.sellQuote(quoteId);
		OrderView view = view(order);
		chat.note(view.quote().quote(), ChatNotes.ordered(order.number()));
		events.ordered(order, view.quote().quote(), view.quote().branch().businessName());
		watchers.changed(view.quote().quote(), QuoteChange.ORDERED, false);
		return view;
	}

	@Transactional(readOnly = true)
	public OrderView see(UUID userId, Viewer viewer, UUID orderId) {
		Order order = orders.find(orderId).orElseThrow(MyOrders::orderNotFound);
		Quote quote = quotes.findAny(order.quoteId()).orElseThrow();
		switch (viewer) {
			case CUSTOMER -> {
				if (!userId.equals(quote.requestedBy())) {
					throw orderNotFound();
				}
			}
			case ADVISOR -> {
				if (!quote.isTakenBy(userId)) {
					throw forbidden("Solo lo ve el asesor que cotizó la cotización.");
				}
			}
			case ADMIN -> {
				// El administrador ve todos
			}
		}
		return view(order);
	}

	/** El asesor que la cotizó confirma la otra dirección. Confirmarla otra vez no cambia nada. */
	@Transactional
	public OrderView confirmDelivery(UUID advisorId, UUID orderId) {
		Order order = orders.lock(orderId).orElseThrow(MyOrders::orderNotFound);
		Quote quote = quotes.findAny(order.quoteId()).orElseThrow();
		if (!quote.isTakenBy(advisorId)) {
			throw forbidden("Solo la confirma el asesor que cotizó la cotización.");
		}
		if (!order.delivery().otherAddress()) {
			throw new ApiException(HttpStatus.CONFLICT, "not_other_address", "No hay dirección que confirmar",
					"El pedido va a la dirección registrada de la sucursal.");
		}
		if (order.delivery().isConfirmed()) {
			return view(order);
		}
		Instant now = clock.instant();
		orders.confirmDelivery(orderId, advisorId, now);
		quotes.touch(quote.quoteId(), now);
		OrderView view = view(orders.find(orderId).orElseThrow());
		events.deliveryConfirmed(view.order(), view.quote().quote(), advisors.firstName(advisorId));
		watchers.changed(view.quote().quote(), QuoteChange.DELIVERY_CONFIRMED, false);
		return view;
	}

	@Transactional(readOnly = true)
	public List<OrderStore.Method> paymentMethods() {
		return orders.activeMethods();
	}

	private boolean isActive(PaymentMethod method) {
		return orders.activeMethods().stream().anyMatch(active -> active.method() == method);
	}

	/** Otra dirección pide la dirección y un municipio que atienda la agencia de la cotización. */
	private Delivery delivery(Quote quote, Confirmation confirmation) {
		if (!confirmation.otherAddress()) {
			return Delivery.toTheBranch();
		}
		String address = confirmation.address() == null ? "" : confirmation.address().strip();
		Integer municipality = confirmation.municipalityId();
		if (address.isEmpty()) {
			throw invalidDelivery("Escribe la dirección de entrega.");
		}
		if (municipality == null) {
			throw invalidDelivery("Escoge el municipio de entrega.");
		}
		if (!places.servedBy(quote.agencyId()).contains(municipality)) {
			throw invalidDelivery("La agencia no atiende ese municipio.");
		}
		String note = confirmation.note() == null || confirmation.note().isBlank() ? null : confirmation.note().strip();
		return Delivery.elsewhere(address, municipality, note);
	}

	/** Con la cotización y el pago, como se muestra. */
	OrderView view(Order order) {
		QuoteView quote = views.of(quotes.findAny(order.quoteId()).orElseThrow());
		Integer municipality = order.delivery().municipalityId();
		return new OrderView(order, quote, municipality == null ? null : places.name(municipality),
				payments.latest(order.orderId()).orElse(null), payments.approved(order.orderId()).orElse(null));
	}

	private static ApiException invalidDelivery(String detail) {
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_delivery", "Revisa la entrega", detail);
	}

	private static ApiException forbidden(String detail) {
		return new ApiException(HttpStatus.FORBIDDEN, "forbidden", "No tienes permiso", detail);
	}

	private static ApiException quoteNotFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "quote_not_found", "No encontramos esa cotización",
				"No existe o no es de tu cuenta.");
	}

	static ApiException orderNotFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "order_not_found", "No encontramos ese pedido",
				"No existe o no es de tu cuenta.");
	}

}
