package co.distrialdana.quotes.application;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteChange;

/** Quienes miran las pendientes de la agencia o la cotización abierta (12-ux-ui/quote-pricing.md#en-vivo). */
@SecondaryPort
public interface QuoteWatchers {

	/**
	 * La cotización quedó como está en {@code quote}. Se avisa solo si la transacción se confirma.
	 * @param wasPending si estaba sin tomar antes del cambio
	 */
	void changed(Quote quote, QuoteChange change, boolean wasPending);

}
