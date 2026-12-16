package co.distrialdana.quotes.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.quotes.domain.Order;
import co.distrialdana.quotes.domain.Payment;
import co.distrialdana.quotes.domain.PaymentMethod;
import co.distrialdana.quotes.domain.PaymentStatus;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteChange;

/**
 * El pago por transferencia en la pasarela (HU-QUO-004, 12-ux-ui/quote-confirm.md#c3-pagar-por-transferencia). Quien
 * dice si se pagó es la pasarela, con su aviso firmado; lo que diga el navegador solo refresca el recibo.
 */
@Service
@PrimaryPort
public class OrderPayments {

	private static final Logger log = LoggerFactory.getLogger(OrderPayments.class);

	/**
	 * Un aviso de la pasarela, ya con la firma revisada.
	 *
	 * @param reference el paymentId de la pasarela
	 * @param status como lo dice la pasarela, por ejemplo APPROVED
	 */
	public record Notice(String eventId, String event, String reference, int sequence, String status,
			BigDecimal amount) {
	}

	private final OrderStore orders;

	private final QuoteStore quotes;

	private final PaymentStore payments;

	private final PaymentGateway gateway;

	private final MyOrders views;

	private final QuoteEvents events;

	private final QuoteWatchers watchers;

	private final Clock clock;

	OrderPayments(OrderStore orders, QuoteStore quotes, PaymentStore payments, PaymentGateway gateway, MyOrders views,
			QuoteEvents events, QuoteWatchers watchers, Clock clock) {
		this.orders = orders;
		this.quotes = quotes;
		this.payments = payments;
		this.gateway = gateway;
		this.views = views;
		this.events = events;
		this.watchers = watchers;
		this.clock = clock;
	}

	/**
	 * Abre un intento en la pasarela por el total del pedido. Si hay uno pendiente, primero lo cancela allá. Si la
	 * pasarela no responde, no se guarda nada.
	 */
	@Transactional
	public PaymentGateway.Started pay(UUID userId, UUID orderId) {
		Order order = orders.lock(orderId).orElseThrow(MyOrders::orderNotFound);
		Quote quote = quotes.findAny(order.quoteId()).orElseThrow();
		if (!userId.equals(quote.requestedBy())) {
			throw MyOrders.orderNotFound();
		}
		if (order.paymentMethod() != PaymentMethod.BANK_TRANSFER) {
			throw new ApiException(HttpStatus.CONFLICT, "not_an_online_payment", "El pedido es contra entrega",
					"Se paga cuando lo recibes.");
		}
		if (payments.approved(orderId).isPresent()) {
			throw new ApiException(HttpStatus.CONFLICT, "order_already_paid", "El pedido ya está pagado",
					"Recibimos tu pago.");
		}
		Instant now = clock.instant();
		payments.latest(orderId)
			.filter(attempt -> attempt.status() == PaymentStatus.PENDING)
			.ifPresent(attempt -> cancel(attempt, now));
		PaymentGateway.Started started = withGateway(() -> gateway.start(orderId, order.total()));
		payments.create(orderId, gateway.name(), started.reference(), order.total(), started.method(), now);
		changed(quote, now);
		return started;
	}

	/**
	 * Aplica un aviso una sola vez: si ya llegó, si es más viejo que el último aplicado o si el pago no existe, se anota
	 * y no cambia nada. Una aprobación por otro monto no paga el pedido.
	 */
	@Transactional
	public void receive(Notice notice) {
		String name = gateway.name();
		if (payments.seen(name, notice.eventId())) {
			return;
		}
		Instant now = clock.instant();
		Payment payment = payments.lockByReference(name, notice.reference()).orElse(null);
		PaymentStatus status = PaymentStatus.fromGateway(notice.status()).orElse(null);
		PaymentStore.Outcome outcome = outcome(payment, notice, status);
		if (!payments.record(name, notice.eventId(), notice.reference(), payment == null ? null : payment.paymentId(),
				notice.event(), notice.sequence(), outcome, now)) {
			return;
		}
		if (outcome == PaymentStore.Outcome.AMOUNT_MISMATCH) {
			log.warn("La pasarela aprobó el pago {} por {} y no por {}: no se aplica", notice.reference(),
					notice.amount(), payment.amount());
		}
		if (outcome != PaymentStore.Outcome.APPLIED) {
			return;
		}
		payments.apply(payment.paymentId(), status, notice.sequence(), now);
		Order order = orders.find(payment.orderId()).orElseThrow();
		Quote quote = quotes.findAny(order.quoteId()).orElseThrow();
		if (status == PaymentStatus.APPROVED) {
			OrderView view = views.view(order);
			events.paid(order, quote, view.quote().branch().businessName());
		}
		changed(quote, now);
	}

	private static PaymentStore.Outcome outcome(Payment payment, Notice notice, PaymentStatus status) {
		if (payment == null) {
			return PaymentStore.Outcome.UNKNOWN_PAYMENT;
		}
		if (status == null || notice.sequence() <= payment.lastSequence()) {
			return PaymentStore.Outcome.STALE;
		}
		if (status == PaymentStatus.APPROVED && notice.amount().compareTo(payment.amount()) != 0) {
			return PaymentStore.Outcome.AMOUNT_MISMATCH;
		}
		return PaymentStore.Outcome.APPLIED;
	}

	/** Si la pasarela ya lo está procesando, no se abre otro. */
	private void cancel(Payment attempt, Instant now) {
		String status = withGateway(() -> gateway.cancel(attempt.reference()));
		if ("PROCESSING".equals(status) || "APPROVED".equals(status)) {
			throw new ApiException(HttpStatus.CONFLICT, "payment_in_progress", "Tu pago se está procesando",
					"Espera a que la pasarela termine con el intento anterior.");
		}
		if ("CANCELLED".equals(status)) {
			payments.cancel(attempt.paymentId(), now);
		}
	}

	/** El recibo de quien la mira vuelve a pedir el pedido. */
	private void changed(Quote quote, Instant now) {
		quotes.touch(quote.quoteId(), now);
		watchers.changed(quotes.findAny(quote.quoteId()).orElseThrow(), QuoteChange.PAYMENT_CHANGED, false);
	}

	private static <T> T withGateway(Supplier<T> call) {
		try {
			return call.get();
		}
		catch (PaymentGateway.Unavailable e) {
			log.warn("La pasarela de pagos no respondió: {}", e.getMessage());
			throw new ApiException(HttpStatus.BAD_GATEWAY, "payment_gateway_unavailable",
					"La pasarela de pagos no responde", "Intenta pagar otra vez en un momento.");
		}
	}

}
