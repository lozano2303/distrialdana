package co.distrialdana.quotes.infrastructure;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import co.distrialdana.quotes.application.QuoteWatchers;
import co.distrialdana.quotes.domain.ChatMessage;
import co.distrialdana.quotes.domain.ChatMessage.Sender;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteChange;
import co.distrialdana.realtime.RealtimeSignals;

/** Avisa al proceso de tiempo real (ADR-016). Solo identificadores: el tiempo real no necesita más. */
@Component
class RealtimeQuoteWatchers implements QuoteWatchers {

	static final String TYPE = "quote_changed";

	static final String CHAT = "quote_chat";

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

	@Override
	public void messageSent(ChatMessage message) {
		signals.notify(CHAT, Map.of("kind", "message", "quoteId", message.quoteId().toString(), "messageId",
				message.messageId().toString()));
	}

	@Override
	public void messagesRead(UUID quoteId, Sender reader, Instant readAt) {
		signals.notify(CHAT, Map.of("kind", "read", "quoteId", quoteId.toString(), "readerType", reader.code(),
				"readAt", readAt.toString()));
	}

}
