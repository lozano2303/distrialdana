package co.distrialdana.quotes.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.Payment;
import co.distrialdana.quotes.domain.PaymentStatus;

/** Los intentos de pago y los avisos de la pasarela. */
@SecondaryPort
public interface PaymentStore {

	/** Qué se hizo con un aviso (payment_webhook_event.outcome). */
	enum Outcome {
		APPLIED, STALE, UNKNOWN_PAYMENT, AMOUNT_MISMATCH
	}

	/** El intento más reciente del pedido. */
	Optional<Payment> latest(UUID orderId);

	/** El intento aprobado del pedido, si tiene. */
	Optional<Payment> approved(UUID orderId);

	void create(UUID orderId, String gateway, String reference, BigDecimal amount, String method, Instant now);

	/** Lo deja cancelado si sigue pendiente. */
	void cancel(long paymentId, Instant now);

	/** Bloqueado hasta que termine la transacción. */
	Optional<Payment> lockByReference(String gateway, String reference);

	/** Si ese aviso ya llegó. */
	boolean seen(String gateway, String eventId);

	/**
	 * Anota el aviso.
	 *
	 * @param paymentId null si no se reconoce
	 * @return false si otro igual se anotó primero
	 */
	boolean record(String gateway, String eventId, String reference, Long paymentId, String eventType, int sequence,
			Outcome outcome, Instant now);

	/** Le pone el estado del aviso y su sequence. */
	void apply(long paymentId, PaymentStatus status, int sequence, Instant now);

}
