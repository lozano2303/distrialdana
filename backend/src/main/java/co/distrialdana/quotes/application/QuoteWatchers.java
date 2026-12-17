package co.distrialdana.quotes.application;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import java.time.Instant;
import java.util.UUID;

import co.distrialdana.quotes.domain.ChatMessage;
import co.distrialdana.quotes.domain.ChatMessage.Sender;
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

	/** Un mensaje nuevo en el chat, también los del sistema (12-ux-ui/quote-chat.md#en-vivo). */
	void messageSent(ChatMessage message);

	/** {@code reader} leyó los mensajes de la otra persona hasta {@code readAt}. */
	void messagesRead(UUID quoteId, Sender reader, Instant readAt);

}
