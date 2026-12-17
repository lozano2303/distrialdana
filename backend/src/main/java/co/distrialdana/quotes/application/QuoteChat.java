package co.distrialdana.quotes.application;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.platform.ApiException;
import co.distrialdana.platform.RateLimit;
import co.distrialdana.platform.RateLimiter;
import co.distrialdana.quotes.domain.ChatMessage;
import co.distrialdana.quotes.domain.ChatMessage.Sender;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteStatus;

/**
 * El chat de la cotización (HU-QUO-008, 12-ux-ui/quote-chat.md). Solo lo ven el cliente que la envió y el asesor que la
 * tomó; para cualquier otro no existe. Se escribe mientras está tomada en revisión o cotizada. Cada cambio de estado
 * deja un mensaje del sistema, y el worker avisa de lo que lleva 1 minuto sin leer, una vez por conversación.
 */
@Service
@PrimaryPort
public class QuoteChat {

	/** 20 mensajes por minuto por persona (por confirmar). */
	static final RateLimit MESSAGES_PER_USER = new RateLimit("chat-user", 20, Duration.ofMinutes(1));

	static final Duration UNREAD = Duration.ofMinutes(1);

	private static final int BATCH = 100;

	private final QuoteStore quotes;

	private final QuoteMessages messages;

	private final QuoteViews views;

	private final QuoteEvents events;

	private final QuoteWatchers watchers;

	private final RateLimiter limiter;

	private final Clock clock;

	private final TransactionTemplate transaction;

	QuoteChat(QuoteStore quotes, QuoteMessages messages, QuoteViews views, QuoteEvents events, QuoteWatchers watchers,
			RateLimiter limiter, Clock clock, PlatformTransactionManager transactions) {
		this.quotes = quotes;
		this.messages = messages;
		this.views = views;
		this.events = events;
		this.watchers = watchers;
		this.limiter = limiter;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactions);
	}

	/** Una página de mensajes; {@code nextCursor} es null cuando no hay más. */
	public record Page(List<ChatMessage> items, String nextCursor) {

		public Page {
			items = List.copyOf(items);
		}

	}

	/** Los más nuevos primero. {@code customer}: si quien pide es el cliente; si no, el asesor. */
	@Transactional(readOnly = true)
	public Page list(UUID userId, boolean customer, UUID quoteId, int limit, String after) {
		see(userId, customer, quoteId);
		Cursor cursor = after == null ? null : Cursor.decode(after);
		List<ChatMessage> found = messages.page(quoteId, cursor == null ? null : cursor.createdAt(),
				cursor == null ? null : cursor.id(), limit + 1);
		String next = null;
		if (found.size() > limit) {
			found = found.subList(0, limit);
			ChatMessage last = found.get(limit - 1);
			next = new Cursor(last.createdAt(), last.messageId()).encode();
		}
		return new Page(found, next);
	}

	/** Lo guarda, sin los espacios del inicio y del final, y la otra persona lo recibe en vivo. */
	@Transactional
	public ChatMessage send(UUID userId, boolean customer, UUID quoteId, String body, String quickAction) {
		limiter.tryConsume(MESSAGES_PER_USER, userId.toString()).ifPresent(wait -> {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_requests", "Demasiados mensajes",
					"Estás enviando muchos mensajes. Espera un momento.", wait);
		});
		Quote quote = quotes.lockAny(quoteId).filter(found -> canSee(found, userId, customer))
			.orElseThrow(QuoteChat::notFound);
		if (!isOpen(quote)) {
			throw new ApiException(HttpStatus.CONFLICT, "chat_closed", "El chat está cerrado",
					quote.status().isOpen() ? "Podrás escribir cuando un asesor tome la solicitud."
							: "Esta cotización terminó.")
				.with("quoteStatus", quote.status().name().toLowerCase(Locale.ROOT));
		}
		ChatMessage message = messages.add(quoteId, customer ? Sender.CUSTOMER : Sender.ADVISOR, userId, body.strip(),
				quickAction, clock.instant());
		watchers.messageSent(message);
		return message;
	}

	/** Marca como leídos los de la otra persona. También en una que ya terminó. */
	@Transactional
	public void markRead(UUID userId, boolean customer, UUID quoteId) {
		see(userId, customer, quoteId);
		Sender reader = customer ? Sender.CUSTOMER : Sender.ADVISOR;
		Instant now = clock.instant();
		if (messages.markRead(quoteId, reader.other(), now) > 0) {
			watchers.messagesRead(quoteId, reader, now);
		}
	}

	/** Para el tiempo real, que ya revisó quién está suscrito. */
	@Transactional(readOnly = true)
	public Optional<ChatMessage> message(UUID messageId) {
		return messages.find(messageId);
	}

	/** El mensaje del sistema de un cambio de estado. Quien llama tiene la transacción del cambio. */
	@Transactional(propagation = Propagation.MANDATORY)
	void note(Quote quote, String text) {
		watchers.messageSent(messages.add(quote.quoteId(), Sender.SYSTEM, null, text, null, clock.instant()));
	}

	/**
	 * El worker: los mensajes que llevan 1 minuto sin leer avisan a la otra persona, una vez por conversación. Si ya no
	 * hay a quién (la soltó el asesor, cambió de asesor o terminó), quedan revisados sin avisar.
	 */
	public void notifyUnread() {
		while (Boolean.TRUE.equals(transaction.execute(status -> notifyBatch()))) {
			// Sigue mientras la tanda venga llena
		}
	}

	private boolean notifyBatch() {
		Instant now = clock.instant();
		List<ChatMessage> due = messages.lockUnnotified(now.minus(UNREAD), BATCH);
		Map<String, List<ChatMessage>> conversations = new LinkedHashMap<>();
		due.forEach(message -> conversations
			.computeIfAbsent(message.quoteId() + ":" + message.sender(), key -> new ArrayList<>())
			.add(message));
		conversations.values().forEach(unread -> {
			ChatMessage first = unread.getFirst();
			Quote quote = quotes.findAny(first.quoteId()).orElseThrow();
			boolean toCustomer = first.sender() == Sender.ADVISOR;
			boolean stillThere = quote.status().isOpen() && quote.advisorId() != null
					&& (!toCustomer || unread.stream().anyMatch(message -> quote.isTakenBy(message.senderId())));
			if (stillThere && !messages.noticePending(quote.quoteId(), first.sender())) {
				events.messagesUnread(quote, views.of(quote).branch().businessName(),
						toCustomer ? quote.requestedBy() : quote.advisorId(), toCustomer);
			}
			messages.markNotified(unread.stream().map(ChatMessage::messageId).toList(), now);
		});
		return due.size() == BATCH;
	}

	private void see(UUID userId, boolean customer, UUID quoteId) {
		quotes.findAny(quoteId).filter(quote -> canSee(quote, userId, customer)).orElseThrow(QuoteChat::notFound);
	}

	private static boolean canSee(Quote quote, UUID userId, boolean customer) {
		return customer ? userId.equals(quote.requestedBy()) : quote.isTakenBy(userId);
	}

	/** Tomada en revisión, o cotizada. */
	private static boolean isOpen(Quote quote) {
		return quote.status() == QuoteStatus.PRICED
				|| (quote.status() == QuoteStatus.IN_REVIEW && quote.advisorId() != null);
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "quote_not_found", "No encontramos esa cotización",
				"No existe o no puedes ver su chat.");
	}

	private record Cursor(Instant createdAt, UUID id) {

		String encode() {
			String raw = createdAt.getEpochSecond() + "_" + createdAt.getNano() + "_" + id;
			return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
		}

		static Cursor decode(String value) {
			try {
				String[] parts = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8).split("_");
				return new Cursor(Instant.ofEpochSecond(Long.parseLong(parts[0]), Integer.parseInt(parts[1])),
						UUID.fromString(parts[2]));
			}
			catch (IllegalArgumentException | ArrayIndexOutOfBoundsException ex) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_cursor", "El cursor no es válido",
						"Usa el nextCursor que devolvió la página anterior.");
			}
		}

	}

}
