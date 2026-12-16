package co.distrialdana.quotes.application;

import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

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

	/** El cliente la confirmó como pedido. */
	void ordered(Order order, Quote quote, String businessName);

	/** La pasarela aprobó el pago del pedido. */
	void paid(Order order, Quote quote, String businessName);

	/** El asesor confirmó la otra dirección del pedido. */
	void deliveryConfirmed(Order order, Quote quote, String advisorName);

}
