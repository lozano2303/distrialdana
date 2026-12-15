package co.distrialdana.quotes.infrastructure;

import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import co.distrialdana.quotes.QuoteRequested;
import co.distrialdana.quotes.application.QuoteEvents;
import co.distrialdana.quotes.domain.Quote;

/** Los eventos del módulo: salen por el Outbox, solo si la transacción se confirma (ADR-002). */
@Component
class ModuleQuoteEvents implements QuoteEvents {

	private final ApplicationEventPublisher events;

	ModuleQuoteEvents(ApplicationEventPublisher events) {
		this.events = events;
	}

	@Override
	public void requested(Quote quote, String businessName) {
		events.publishEvent(new QuoteRequested(UUID.randomUUID(), quote.quoteId(), quote.number(), quote.agencyId(),
				businessName, quote.totalBoxes()));
	}

}
