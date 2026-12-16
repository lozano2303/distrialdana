package co.distrialdana.quotes;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * El cliente confirmó la cotización como pedido (HU-QUO-004). Notificaciones le avisa al asesor que la cotizó; catalog
 * ya descontó las cajas en la misma transacción.
 *
 * @param paymentMethod el código, por ejemplo cash_on_delivery
 */
public record OrderPlaced(UUID eventId, UUID orderId, String orderNumber, UUID quoteId, UUID advisorId,
		String businessName, BigDecimal totalAmount, String paymentMethod) {
}
