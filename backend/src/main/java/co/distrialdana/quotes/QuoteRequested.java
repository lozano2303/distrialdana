package co.distrialdana.quotes;

import java.util.UUID;

/**
 * Un cliente envió su carrito para cotizar (02-domain/domain-events.md, HU-QUO-002). Notificaciones les avisa a los
 * asesores de la agencia y a los que no tienen agencia.
 *
 * @param eventId para que el mismo evento no genere dos veces el aviso
 * @param agencyId la agencia que atiende la sucursal, como estaba al enviarla
 */
public record QuoteRequested(UUID eventId, UUID quoteId, String quoteNumber, int agencyId, String businessName,
		int totalBoxes) {
}
