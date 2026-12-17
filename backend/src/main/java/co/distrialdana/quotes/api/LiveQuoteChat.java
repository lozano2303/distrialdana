package co.distrialdana.quotes.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import co.distrialdana.quotes.application.QuoteChat;
import co.distrialdana.realtime.RealtimeMessenger;
import co.distrialdana.realtime.RealtimeRoute;

/**
 * El chat en vivo por {@code /topic/quotes/{quoteId}} (07-api/realtime.md): el mensaje nuevo completo y cuándo la otra
 * persona leyó. Quién se suscribe lo decide {@link LiveQuotes}.
 */
@Component
@Profile("realtime")
class LiveQuoteChat implements RealtimeRoute {

	/** El aviso que manda {@code RealtimeQuoteWatchers}. */
	static final String TYPE = "quote_chat";

	private final QuoteChat chat;

	LiveQuoteChat(QuoteChat chat) {
		this.chat = chat;
	}

	@Override
	public String type() {
		return TYPE;
	}

	@Override
	public void deliver(Map<String, String> ids, RealtimeMessenger messenger) {
		String topic = "/topic/quotes/" + ids.get("quoteId");
		if ("read".equals(ids.get("kind"))) {
			messenger.toTopic(topic, "quote_messages_read", Map.of("quoteId", ids.get("quoteId"), "readerType",
					ids.get("readerType"), "readAt", ids.get("readAt")));
			return;
		}
		chat.message(UUID.fromString(ids.get("messageId"))).ifPresent(message -> {
			Map<String, Object> data = new LinkedHashMap<>();
			data.put("quoteId", message.quoteId().toString());
			data.put("messageId", message.messageId().toString());
			data.put("senderType", message.sender().code());
			data.put("body", message.body());
			data.put("quickAction", message.quickAction());
			data.put("readAt", message.readAt() == null ? null : message.readAt().toString());
			data.put("createdAt", message.createdAt().toString());
			messenger.toTopic(topic, "quote_message_created", data);
		});
	}

}
