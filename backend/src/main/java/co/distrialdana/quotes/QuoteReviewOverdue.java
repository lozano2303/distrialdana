package co.distrialdana.quotes;

import java.time.Instant;
import java.util.UUID;

/**
 * Una solicitud lleva 15 minutos (recordatorio 1) o 1 hora (recordatorio 2) de horario laboral sin precios (HU-QUO-013).
 * Notificaciones avisa a los asesores de la agencia, o a quien la tomó; el segundo, también a los administradores.
 *
 * @param advisorId null si nadie la ha tomado
 * @param remindedAt cuándo tocaba el recordatorio
 */
public record QuoteReviewOverdue(UUID eventId, UUID quoteId, String quoteNumber, int agencyId, String businessName,
		UUID advisorId, int reminder, Instant remindedAt, Instant expiresAt) {
}
