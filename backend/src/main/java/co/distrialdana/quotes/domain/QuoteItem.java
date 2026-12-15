package co.distrialdana.quotes.domain;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Un producto de la cotización, como estaba al enviarla.
 *
 * @param pricePerBox lo pone el asesor, sin IVA; null mientras está en revisión, igual que {@code lineTotal}
 */
public record QuoteItem(long quoteItemId, UUID presentationId, String reference, String description, int unitsPerBox,
		int boxes, BigDecimal pricePerBox, BigDecimal lineTotal) {
}
