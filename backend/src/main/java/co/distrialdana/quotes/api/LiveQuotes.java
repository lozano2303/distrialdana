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
 * tomó, y las pendientes, por la cola personal de quienes atienden esa agencia. Los mensajes llevan identificadores: la
 * web vuelve a pedir lo demás.
 */
@Component
@Profile("realtime")
class LiveQuotes implements RealtimeRoute, RealtimeDestination {

	/** El aviso que manda {@code RealtimeQuoteWatchers}. */
	static final String TYPE = "quote_changed";

	/** Con el id completo, así que un comodín del intermediario no pasa. */
	private static final Pattern QUOTE = Pattern
		.compile("/topic/quotes/([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})");

	private static final String REQUESTS = "/queue/quote-requests";

	private final AdvisorQuotes quotes;

	LiveQuotes(AdvisorQuotes quotes) {
		this.quotes = quotes;
	}

	/** La cola de pendientes es personal: cada quien recibe solo lo de sus agencias, así que cualquiera se suscribe. */
	@Override
	public boolean accepts(String destination, Subscriber subscriber) {
		if (destination.equals("/user" + REQUESTS)) {
			return true;
		}
		Matcher quote = QUOTE.matcher(destination);
		return quote.matches() && quotes.canWatch(subscriber.userId(), UUID.fromString(quote.group(1)));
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
			case CANCELLED, RETURNED_TO_CART -> Boolean.parseBoolean(ids.get("wasPending")) ? "quote_request_cancelled" : null;
			case PRICED, ORDERED, DELIVERY_CONFIRMED, PAYMENT_CHANGED -> null;
		};
		if (type != null) {
			int agencyId = Integer.parseInt(ids.get("agencyId"));
			Map<String, Object> data = Map.of("quoteId", quoteId, "agencyId", agencyId);
			quotes.watchingRequestsOf(agencyId).forEach(userId -> messenger.toUser(userId, REQUESTS, type, data));
		}
	}

}
