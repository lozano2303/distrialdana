package co.distrialdana.quotes;

import java.time.Instant;
import java.util.UUID;

/**
 * Pasó 1 hora de horario laboral desde que la cotización tiene precios y el cliente no la confirma (HU-QUO-015).
 *
 * @param remindedAt cuándo tocaba el recordatorio
 */
public record QuoteOfferOverdue(UUID eventId, UUID quoteId, String quoteNumber, UUID customerUserId, Instant remindedAt,
		Instant expiresAt) {
}
