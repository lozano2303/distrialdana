package co.distrialdana.quotes;

import java.util.UUID;

/**
 * El cliente devolvió la cotización a su carrito para ajustar las cantidades (HU-QUO-005). Si un asesor la había tomado,
 * Notificaciones le avisa.
 *
 * @param advisorId null si nadie la había tomado
 */
public record QuoteReturnedToCart(UUID eventId, UUID quoteId, String quoteNumber, String businessName, UUID advisorId) {
}
