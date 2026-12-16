package co.distrialdana.quotes;

import java.util.UUID;

/**
 * La cotización se canceló sola: pasaron 2 horas de horario laboral con precios sin que el cliente la confirmara
 * (HU-QUO-015). Notificaciones avisa al cliente y al asesor que la cotizó.
 */
public record QuoteOfferExpired(UUID eventId, UUID quoteId, String quoteNumber, String businessName, UUID advisorId,
		UUID customerUserId) {
}
