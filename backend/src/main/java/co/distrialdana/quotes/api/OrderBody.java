package co.distrialdana.quotes.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import co.distrialdana.quotes.application.OrderView;
import co.distrialdana.quotes.domain.Order;
import co.distrialdana.quotes.domain.PaymentMethod;
import co.distrialdana.quotes.domain.Quote;

/**
 * Un pedido, como lo responden confirmar, ver y confirmar la dirección (Order en 07-quotes.yaml).
 */
record OrderBody(UUID orderId, String orderNumber, UUID quoteId, String quoteNumber, String status,
		String customerName, QuoteBody.BranchBody branch, String advisorName, String paymentMethod, PaymentBody payment,
		String deliveryType, String deliveryAddress, String deliveryMunicipalityName, String deliveryNote,
		boolean deliveryConfirmed, Instant deliveryConfirmedAt, String subtotalAmount, String taxAmount, String taxRate,
		String totalAmount, List<QuoteBody.ItemBody> items, String rejectionReason, List<ChangeBody> history,
		Instant createdAt) {

	OrderBody {
		items = List.copyOf(items);
		history = List.copyOf(history);
	}

	/**
	 * @param state on_delivery, awaiting o paid
	 * @param lastAttemptStatus el último intento en la pasarela; null si no hay
	 */
	record PaymentBody(String state, String lastAttemptStatus, Instant paidAt) {
	}

	record ChangeBody(String status, String note, Instant createdAt) {
	}

	/** Contra entrega no tiene intentos; con transferencia, está pagado cuando tiene uno aprobado. */
	private static PaymentBody payment(OrderView view) {
		String last = view.lastAttempt() == null ? null : view.lastAttempt().status().code();
		if (view.order().paymentMethod() == PaymentMethod.CASH_ON_DELIVERY) {
			return new PaymentBody("on_delivery", last, null);
		}
		return view.paid() == null ? new PaymentBody("awaiting", last, null)
				: new PaymentBody("paid", last, view.paid().paidAt());
	}

	static OrderBody of(OrderView view) {
		Order order = view.order();
		Quote quote = view.quote().quote();
		PaymentBody payment = payment(view);
		return new OrderBody(order.orderId(), order.number(), quote.quoteId(), quote.number(), order.status(),
				view.quote().branch().businessName(), QuoteBody.BranchBody.of(view.quote()), view.quote().advisorName(),
				order.paymentMethod().code(), payment,
				order.delivery().otherAddress() ? "other_address" : "registered_address", order.delivery().address(),
				view.municipalityName(), order.delivery().note(), order.delivery().isConfirmed(),
				order.delivery().confirmedAt(), QuoteBody.money(order.subtotal()), QuoteBody.money(order.tax()),
				QuoteBody.money(quote.amounts().taxRate()), QuoteBody.money(order.total()),
				QuoteBody.items(quote), null,
				order.history()
					.stream()
					.map(change -> new ChangeBody(change.status(), change.note(), change.at()))
					.toList(),
				order.createdAt());
	}

}
