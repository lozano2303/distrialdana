package co.distrialdana.quotes;

import java.util.UUID;

/**
 * El cliente canceló la cotización (HU-QUO-006). Si un asesor la había tomado, Notificaciones le avisa.
 *
 * @param advisorId null si nadie la había tomado
 */
public record QuoteCancelled(UUID eventId, UUID quoteId, String quoteNumber, String businessName, UUID advisorId) {
}
