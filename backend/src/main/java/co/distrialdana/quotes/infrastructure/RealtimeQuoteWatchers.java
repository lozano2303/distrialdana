package co.distrialdana.quotes.infrastructure;

import java.util.Map;

import org.springframework.stereotype.Component;

import co.distrialdana.quotes.application.QuoteWatchers;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteChange;
import co.distrialdana.realtime.RealtimeSignals;

/** Avisa al proceso de tiempo real (ADR-016). Solo identificadores: el tiempo real no necesita más. */
@Component
class RealtimeQuoteWatchers implements QuoteWatchers {

	static final String TYPE = "quote_changed";

	private final RealtimeSignals signals;

	RealtimeQuoteWatchers(RealtimeSignals signals) {
		this.signals = signals;
	}

	@Override
	public void changed(Quote quote, QuoteChange change, boolean wasPending) {
		signals.notify(TYPE,
				Map.of("quoteId", quote.quoteId().toString(), "version", String.valueOf(quote.version()), "agencyId",
						String.valueOf(quote.agencyId()), "change", change.name(), "wasPending",
						String.valueOf(wasPending)));
	}

}
