package co.distrialdana.quotes.domain;

import java.util.UUID;

/** Un producto de la cotización, como estaba al enviarla. */
public record QuoteItem(long quoteItemId, UUID presentationId, String reference, String description, int unitsPerBox,
		int boxes) {
}
