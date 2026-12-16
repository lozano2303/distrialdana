package co.distrialdana.quotes.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Un pedido, que nace al confirmar una cotización cotizada (HU-QUO-004). Copia los montos de la cotización.
 *
 * @param status el código del estado, por ejemplo confirmed
 * @param confirmedBy la cuenta que lo confirmó
 */
public record Order(UUID orderId, String number, UUID quoteId, String status, UUID customerId, UUID confirmedBy,
		PaymentMethod paymentMethod, Delivery delivery, BigDecimal subtotal, BigDecimal tax, BigDecimal total,
		Instant createdAt, long version, List<Change> history) {

	/** Un estado por el que pasó. */
	public record Change(String status, String note, Instant at) {
	}

	public Order {
		history = List.copyOf(history);
	}

}
