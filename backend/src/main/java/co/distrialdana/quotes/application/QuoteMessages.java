package co.distrialdana.quotes.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.ChatMessage;
import co.distrialdana.quotes.domain.ChatMessage.Sender;

/** Los mensajes del chat guardados (07-quotes.dbml, quote_message). Quien llama ya revisó quién puede verlos. */
@SecondaryPort
public interface QuoteMessages {

	/** @param senderId null en los del sistema */
	ChatMessage add(UUID quoteId, Sender sender, UUID senderId, String body, String quickAction, Instant now);

	Optional<ChatMessage> find(UUID messageId);

	/**
	 * Los más nuevos primero.
	 * @param afterAt con {@code afterId}, desde dónde sigue; null para empezar por el más nuevo
	 */
	List<ChatMessage> page(UUID quoteId, Instant afterAt, UUID afterId, int limit);

	/**
	 * Marca como leídos los de {@code from} que no lo estaban.
	 * @return cuántos marcó
	 */
	int markRead(UUID quoteId, Sender from, Instant now);

	/** Bloquea los de cliente o asesor sin leer ni revisar, escritos hasta {@code before}. Los que otro bloqueó se saltan. */
	List<ChatMessage> lockUnnotified(Instant before, int limit);

	/** Si en esa conversación ya se avisó por uno de {@code from} que sigue sin leer. */
	boolean noticePending(UUID quoteId, Sender from);

	void markNotified(Collection<UUID> messageIds, Instant now);

}
