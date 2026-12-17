package co.distrialdana.quotes;

import java.util.UUID;

/**
 * Un mensaje del chat lleva 1 minuto sin leer y en esa conversación no había otro avisado y sin leer (HU-QUO-008,
 * 12-ux-ui/quote-chat.md#avisos). Notificaciones le avisa a la otra persona, sin el texto del mensaje.
 *
 * @param toCustomer si lo escribió el asesor y el aviso es para el cliente
 */
public record QuoteMessagesUnread(UUID eventId, UUID quoteId, String quoteNumber, String businessName,
		UUID recipientId, boolean toCustomer) {
}
