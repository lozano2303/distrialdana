package co.distrialdana.quotes.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Una cotización (HU-QUO-002 y HU-QUO-003). {@code agencyId} es la que atendía la sucursal al enviarla: de ahí están
 * apartadas las cajas, aunque el ERP después la cambie.
 *
 * @param requestedBy la cuenta que la envió
 * @param advisorId el asesor que la tomó; null mientras nadie la toma, igual que {@code takenAt}
 * @param amounts null mientras no tiene precios
 * @param cancelReason null si no está cancelada, igual que {@code cancelledAt}
 */
public record Quote(UUID quoteId, String number, QuoteStatus status, UUID customerId, UUID requestedBy, int agencyId,
		Instant requestedAt, UUID advisorId, Instant takenAt, Instant pricedAt, Amounts amounts, String cancelReason,
		Instant cancelledAt, List<QuoteItem> items, long version) {

	/** Los montos que calculó la plataforma al ponerle precios (12-ux-ui/quote-pricing.md#reglas). */
	public record Amounts(BigDecimal subtotal, BigDecimal tax, BigDecimal total, BigDecimal taxRate) {
	}

	public Quote {
		items = List.copyOf(items);
	}

	public int totalBoxes() {
		return items.stream().mapToInt(QuoteItem::boxes).sum();
	}

	/** Si la tomó esa persona. */
	public boolean isTakenBy(UUID userId) {
		return userId.equals(advisorId);
	}

}
