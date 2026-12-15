package co.distrialdana.quotes.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Una cotización (HU-QUO-002). {@code agencyId} es la que atendía la sucursal al enviarla: de ahí están apartadas las
 * cajas, aunque el ERP después la cambie.
 *
 * @param cancelReason null si no está cancelada, igual que {@code cancelledAt}
 */
public record Quote(UUID quoteId, String number, QuoteStatus status, UUID customerId, int agencyId,
		Instant requestedAt, String cancelReason, Instant cancelledAt, List<QuoteItem> items, long version) {

	public Quote {
		items = List.copyOf(items);
	}

	public int totalBoxes() {
		return items.stream().mapToInt(QuoteItem::boxes).sum();
	}

}
