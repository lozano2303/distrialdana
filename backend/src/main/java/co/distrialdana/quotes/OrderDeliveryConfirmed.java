package co.distrialdana.quotes;

import java.util.UUID;

/**
 * El asesor confirmó la otra dirección de entrega del pedido (HU-QUO-004). Notificaciones le avisa al cliente.
 *
 * @param customerUserId la cuenta que confirmó el pedido
 * @param advisorName solo el nombre del asesor
 */
public record OrderDeliveryConfirmed(UUID eventId, UUID orderId, String orderNumber, UUID customerUserId,
		String advisorName) {
}
