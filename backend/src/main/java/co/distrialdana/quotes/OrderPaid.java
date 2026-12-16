package co.distrialdana.quotes;

import java.util.UUID;

/**
 * La pasarela aprobó el pago del pedido (HU-QUO-004). Notificaciones les avisa al asesor que la cotizó y al cliente.
 *
 * @param customerUserId la cuenta que confirmó el pedido
 */
public record OrderPaid(UUID eventId, UUID orderId, String orderNumber, UUID quoteId, UUID advisorId,
		UUID customerUserId, String businessName) {
}
