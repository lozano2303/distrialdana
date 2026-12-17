package co.distrialdana.quotes.api;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import co.distrialdana.quotes.application.QuoteView;
import co.distrialdana.quotes.domain.Quote;

/**
 * Una cotización completa, como la responden enviar, ver, cancelar, tomar, devolver y poner precios. El dinero va como
 * texto con dos decimales, como en todo el contrato.
 */
record QuoteBody(UUID quoteId, String quoteNumber, String status, BranchBody branch, int totalBoxes, int totalItems,
		int agencyId, String customerName, String subtotalAmount, String taxAmount, String totalAmount, String taxRate,
		Instant requestedAt, String advisorName, Instant takenAt, Instant pricedAt, String cancelReason,
		Instant cancelledAt, Instant returnedAt, UUID orderId, String orderNumber, Instant reviewExpiresAt,
		Instant offerExpiresAt, List<ItemBody> items) {

	QuoteBody {
		items = List.copyOf(items);
	}

	record BranchBody(UUID customerId, String address, String municipalityName) {

		static BranchBody of(QuoteView view) {
			return new BranchBody(view.quote().customerId(), view.branch().address(),
					view.branch().municipalityName());
		}

	}

	record ItemBody(long quoteItemId, UUID presentationId, String reference, String description, int unitsPerBox,
			int boxes, String pricePerBox, String lineTotal) {
	}

	/** Para el personal, con el motivo real si la canceló el asesor. */
	static QuoteBody forStaff(QuoteView view) {
		return of(view, view.quote().cancelReason());
	}

	static QuoteBody forCustomer(QuoteView view) {
		return of(view, view.quote().cancelReasonForCustomer());
	}

	private static QuoteBody of(QuoteView view, String cancelReason) {
		Quote quote = view.quote();
		Quote.Amounts amounts = quote.amounts();
		return new QuoteBody(quote.quoteId(), quote.number(), status(quote), BranchBody.of(view), quote.totalBoxes(),
				quote.items().size(), quote.agencyId(), view.branch().businessName(),
				amounts == null ? null : money(amounts.subtotal()), amounts == null ? null : money(amounts.tax()),
				total(quote), money(view.taxRate()), quote.requestedAt(),
				view.advisorName(), quote.takenAt(), quote.pricedAt(), cancelReason, quote.cancelledAt(),
				quote.returnedAt(), orderId(view), orderNumber(view), quote.deadlines().reviewExpiresAt(),
				quote.deadlines().offerExpiresAt(), items(quote));
	}

	static List<ItemBody> items(Quote quote) {
		return quote.items()
			.stream()
			.map(item -> new ItemBody(item.quoteItemId(), item.presentationId(), item.reference(), item.description(),
					item.unitsPerBox(), item.boxes(), money(item.pricePerBox()), money(item.lineTotal())))
			.toList();
	}

	static UUID orderId(QuoteView view) {
		return view.order() == null ? null : view.order().orderId();
	}

	static String orderNumber(QuoteView view) {
		return view.order() == null ? null : view.order().number();
	}

	static String status(Quote quote) {
		return quote.status().name().toLowerCase(Locale.ROOT);
	}

	static String total(Quote quote) {
		return quote.amounts() == null ? null : money(quote.amounts().total());
	}

	/** Con dos decimales; null se queda null. */
	static String money(BigDecimal amount) {
		return amount == null ? null : amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
	}

}
