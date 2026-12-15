package co.distrialdana.quotes;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * El asesor le puso precios a la cotización (HU-QUO-003). Notificaciones le avisa al cliente.
 *
 * @param customerUserId la cuenta que la envió
 */
public record QuotePriced(UUID eventId, UUID quoteId, String quoteNumber, UUID customerUserId,
		BigDecimal totalAmount) {
}
