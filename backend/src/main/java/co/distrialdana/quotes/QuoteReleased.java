package co.distrialdana.quotes;

import java.util.UUID;

/**
 * El asesor devolvió la solicitud a pendientes (12-ux-ui/quote-pricing.md#p2-tomar). Notificaciones se la vuelve a
 * anunciar a los asesores de la agencia, menos a quien la soltó.
 */
public record QuoteReleased(UUID eventId, UUID quoteId, String quoteNumber, int agencyId, String businessName,
		int totalBoxes, UUID releasedBy) {
}
