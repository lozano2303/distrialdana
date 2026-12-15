package co.distrialdana.quotes.application;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.Quote;

/** Lo que se les cuenta a los demás módulos, después de guardar (ADR-002). */
@SecondaryPort
public interface QuoteEvents {

	void requested(Quote quote, String businessName);

}
