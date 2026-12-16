package co.distrialdana.quotes;

import java.util.UUID;

/**
 * La solicitud se canceló sola: pasaron 2 horas de horario laboral sin precios (HU-QUO-013). Notificaciones avisa al
 * cliente y a quien la había tomado.
 *
 * @param advisorId null si nadie la había tomado
 */
public record QuoteReviewExpired(UUID eventId, UUID quoteId, String quoteNumber, String businessName, UUID advisorId,
		UUID customerUserId) {
}
