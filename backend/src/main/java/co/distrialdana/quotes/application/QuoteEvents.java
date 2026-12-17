package co.distrialdana.quotes.application;

import java.time.Instant;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.AdvisorCancelReason;
import co.distrialdana.quotes.domain.Order;
import co.distrialdana.quotes.domain.Quote;

/** Lo que se les cuenta a los demás módulos, después de guardar (ADR-002). */
@SecondaryPort
public interface QuoteEvents {

	void requested(Quote quote, String businessName);

	void taken(Quote quote);

	void released(Quote quote, String businessName, UUID releasedBy);

	void priced(Quote quote);

	/** El cliente la canceló. */
	void cancelled(Quote quote, String businessName);

	/** La canceló el asesor que la tomó (HU-QUO-014). {@code note} null si no escribió nada. */
	void cancelledByAdvisor(Quote quote, String businessName, AdvisorCancelReason reason, String note);

	/** El cliente la devolvió a su carrito para ajustar las cantidades. */
	void returnedToCart(Quote quote, String businessName);

	/** El cliente la confirmó como pedido. */
	void ordered(Order order, Quote quote, String businessName);

	/** La pasarela aprobó el pago del pedido. */
	void paid(Order order, Quote quote, String businessName);

	/** El asesor confirmó la otra dirección del pedido. */
	void deliveryConfirmed(Order order, Quote quote, String advisorName);

	/** @param reminder 1 a los 15 minutos, 2 a la hora */
	void reviewOverdue(Quote quote, String businessName, int reminder, Instant remindedAt);

	void reviewExpired(Quote quote, String businessName);

	void offerOverdue(Quote quote, Instant remindedAt);

	void offerExpired(Quote quote, String businessName);

	/**
	 * Un mensaje del chat lleva 1 minuto sin leer (HU-QUO-008).
	 * @param toCustomer si lo escribió el asesor y el aviso es para el cliente
	 */
	void messagesUnread(Quote quote, String businessName, UUID recipientId, boolean toCustomer);

}
