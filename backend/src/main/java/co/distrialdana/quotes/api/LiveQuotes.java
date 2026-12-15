package co.distrialdana.quotes.api;

import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import co.distrialdana.quotes.application.AdvisorQuotes;
import co.distrialdana.quotes.domain.QuoteChange;
import co.distrialdana.realtime.RealtimeDestination;
import co.distrialdana.realtime.RealtimeMessenger;
import co.distrialdana.realtime.RealtimeRoute;
import co.distrialdana.realtime.Subscriber;

/**
 * Las cotizaciones en vivo (07-api/realtime.md): la cotización abierta, para el cliente que la envió y el asesor que la
 * tomó, y las pendientes de cada agencia, para sus asesores. Los mensajes llevan identificadores: la web vuelve a pedir
 * lo demás.
 */
@Component
@Profile("realtime")
class LiveQuotes implements RealtimeRoute, RealtimeDestination {

	/** El aviso que manda {@code RealtimeQuoteWatchers}. */
	static final String TYPE = "quote_changed";

	private static final String UUID_PATTERN = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}";

	/** Con el id completo, así que un comodín del intermediario no pasa. */
	private static final Pattern QUOTE = Pattern.compile("/topic/quotes/(" + UUID_PATTERN + ")");

	private static final Pattern AGENCY = Pattern.compile("/topic/agencies/(\\d{1,9})/quote-requests");

	private final AdvisorQuotes quotes;

	LiveQuotes(AdvisorQuotes quotes) {
		this.quotes = quotes;
	}

	@Override
	public boolean accepts(String destination, Subscriber subscriber) {
		Matcher quote = QUOTE.matcher(destination);
		if (quote.matches()) {
			return quotes.canWatch(subscriber.userId(), UUID.fromString(quote.group(1)));
		}
		Matcher agency = AGENCY.matcher(destination);
		return agency.matches()
				&& quotes.canWatchAgency(subscriber.userId(), subscriber.roles(), Integer.parseInt(agency.group(1)));
	}

	@Override
	public String type() {
		return TYPE;
	}

	@Override
	public void deliver(Map<String, String> ids, RealtimeMessenger messenger) {
		String quoteId = ids.get("quoteId");
		QuoteChange change = QuoteChange.valueOf(ids.get("change"));
		if (change != QuoteChange.REQUESTED) {
			messenger.toTopic("/topic/quotes/" + quoteId, "quote_status_changed",
					Map.of("quoteId", quoteId, "version", Long.parseLong(ids.get("version"))));
		}
		String type = switch (change) {
			case REQUESTED, RELEASED -> "quote_request_created";
			case TAKEN -> "quote_request_taken";
			case CANCELLED -> Boolean.parseBoolean(ids.get("wasPending")) ? "quote_request_cancelled" : null;
			case PRICED -> null;
		};
		if (type != null) {
			messenger.toTopic("/topic/agencies/" + ids.get("agencyId") + "/quote-requests", type,
					Map.of("quoteId", quoteId));
		}
	}

}
