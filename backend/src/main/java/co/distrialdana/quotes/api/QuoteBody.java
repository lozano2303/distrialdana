package co.distrialdana.quotes.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import co.distrialdana.quotes.application.QuoteView;
import co.distrialdana.quotes.domain.Quote;

/** Una cotización completa, como la responden enviar, ver y cancelar. Los precios llegan con HU-QUO-003. */
record QuoteBody(UUID quoteId, String quoteNumber, String status, BranchBody branch, int totalBoxes,
		BigDecimal totalAmount, Instant requestedAt, String cancelReason, Instant cancelledAt, List<ItemBody> items) {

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
			int boxes, BigDecimal pricePerBox, BigDecimal lineTotal) {
	}

	static QuoteBody of(QuoteView view) {
		Quote quote = view.quote();
		return new QuoteBody(quote.quoteId(), quote.number(), quote.status().name().toLowerCase(Locale.ROOT),
				BranchBody.of(view), quote.totalBoxes(), null, quote.requestedAt(), quote.cancelReason(),
				quote.cancelledAt(),
				quote.items()
					.stream()
					.map(item -> new ItemBody(item.quoteItemId(), item.presentationId(), item.reference(),
							item.description(), item.unitsPerBox(), item.boxes(), null, null))
					.toList());
	}

}
