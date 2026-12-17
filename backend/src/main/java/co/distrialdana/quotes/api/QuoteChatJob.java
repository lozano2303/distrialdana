package co.distrialdana.quotes.api;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import co.distrialdana.quotes.application.QuoteChat;

/** En el worker: cada minuto avisa de los mensajes del chat que llevan 1 minuto sin leer (12-ux-ui/quote-chat.md). */
@Component
@Profile("worker")
class QuoteChatJob {

	private final QuoteChat chat;

	QuoteChatJob(QuoteChat chat) {
		this.chat = chat;
	}

	@Scheduled(fixedDelayString = "${distrialdana.quotes.chat.every:1m}", initialDelayString = "30s")
	void run() {
		chat.notifyUnread();
	}

}
