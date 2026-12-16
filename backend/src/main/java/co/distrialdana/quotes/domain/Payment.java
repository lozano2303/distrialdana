package co.distrialdana.quotes.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Un intento de pago de un pedido en la pasarela.
 *
 * @param reference el paymentId que dio la pasarela
 * @param lastSequence el último aviso aplicado; uno menor o igual no cambia nada
 * @param paidAt cuándo se aprobó; null si no está aprobado
 */
public record Payment(long paymentId, UUID orderId, String reference, BigDecimal amount, PaymentStatus status,
		int lastSequence, Instant paidAt) {
}
