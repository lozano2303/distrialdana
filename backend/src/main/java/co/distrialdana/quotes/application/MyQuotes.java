package co.distrialdana.quotes.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.quotes.application.QuoteStore.NewItem;
import co.distrialdana.quotes.domain.Branch;
import co.distrialdana.quotes.domain.CancelMotive;
import co.distrialdana.quotes.domain.ChatNotes;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteActivity;
import co.distrialdana.quotes.domain.QuoteChange;
import co.distrialdana.quotes.domain.QuoteLimits;
import co.distrialdana.quotes.domain.QuoteStatus;

/**
 * Mis cotizaciones (HU-QUO-006 y HU-QUO-007, 12-ux-ui/quote-request.md): verlas y cancelarlas. Las crea {@link MyCart}
 * al enviar el carrito.
 */
@Service
@PrimaryPort
public class MyQuotes {

	/** El día de los límites y el año del número son los de Colombia. */
	private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

	private final QuoteStore quotes;

	private final QuoteViews views;

	private final Stock stock;

	private final QuoteEvents events;

	private final QuoteWatchers watchers;

	private final Clock clock;

	private final QuoteLimits limits;

	private final QuoteDeadlines deadlines;

	private final QuoteChat chat;

	MyQuotes(QuoteStore quotes, QuoteViews views, Stock stock, QuoteEvents events, QuoteWatchers watchers, Clock clock,
			QuoteDeadlines deadlines, QuoteChat chat,
			@Value("${distrialdana.quotes.max-open}") int maxOpen,
			@Value("${distrialdana.quotes.max-cancellations-per-day}") int maxCancellations) {
		this.quotes = quotes;
		this.views = views;
		this.stock = stock;
		this.events = events;
		this.watchers = watchers;
		this.clock = clock;
		this.limits = new QuoteLimits(maxOpen, maxCancellations);
		this.deadlines = deadlines;
		this.chat = chat;
	}

	public QuoteLimits limits() {
		return limits;
	}

	/** Lo que cuenta para los límites de la cuenta. */
	@Transactional(readOnly = true)
	public QuoteActivity activity(UUID userId) {
		return quotes.activity(userId,
				clock.instant().atZone(COLOMBIA).toLocalDate().atStartOfDay(COLOMBIA).toInstant());
	}

	/** Crea la cotización con las cajas que el carrito ya tiene apartadas. Quien llama tiene bloqueado el carrito. */
	@Transactional(propagation = Propagation.MANDATORY)
	public QuoteView create(UUID userId, UUID cartId, Branch branch, List<NewItem> items) {
		Instant now = clock.instant();
		Quote quote = deadlines.startReview(quotes.create(userId, branch.customerId(), branch.agencyId(), items,
				now.atZone(COLOMBIA).getYear(), now), now);
		stock.moveToReview(cartId, quote.quoteId());
		QuoteView view = views.of(quote);
		events.requested(quote, view.branch().businessName());
		watchers.changed(quote, QuoteChange.REQUESTED, false);
		return view;
	}

	@Transactional(readOnly = true)
	public QuoteView.Page list(UUID userId, QuoteStatus status, int page, int size) {
		return views.page(quotes.list(userId, status, page, size), quotes.count(userId, status));
	}

	@Transactional(readOnly = true)
	public QuoteView see(UUID userId, UUID quoteId) {
		return views.of(quotes.find(userId, quoteId).orElseThrow(MyQuotes::notFound));
	}

	/**
	 * La cancela mientras esté abierta y suelta sus cajas. No tiene sanción. Si un asesor la había tomado, le llega el
	 * aviso. {@code motive} null si no lo dijo.
	 */
	@Transactional
	public QuoteView cancel(UUID userId, UUID quoteId, CancelMotive motive) {
		Quote quote = lockOpen(userId, quoteId, "Esta cotización ya no se puede cancelar.");
		quotes.cancelByCustomer(quoteId, userId, motive, clock.instant());
		stock.releaseQuote(quoteId);
		QuoteView cancelled = views.of(quotes.find(userId, quoteId).orElseThrow());
		chat.note(cancelled.quote(), ChatNotes.cancelled(cancelled.quote().cancelReason()));
		events.cancelled(cancelled.quote(), cancelled.branch().businessName());
		watchers.changed(cancelled.quote(), QuoteChange.CANCELLED,
				quote.advisorId() == null && quote.status() == QuoteStatus.IN_REVIEW);
		return cancelled;
	}

	/**
	 * La bloquea para devolverla al carrito (HU-QUO-005), si sigue abierta. Quien llama ya tiene bloqueado el carrito: el
	 * mismo orden que al enviarla.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Quote lockToReturn(UUID userId, UUID quoteId) {
		return lockOpen(userId, quoteId, "Esta cotización ya no se puede ajustar.");
	}

	/**
	 * Queda devuelta al carrito, sin plazos, y sus cajas pasan apartadas al carrito por {@code reservation}. No cuenta
	 * como cancelación. Si un asesor la había tomado, le llega el aviso.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void returnToCart(UUID userId, Quote quote, UUID cartId, Duration reservation) {
		quotes.returnToCart(quote.quoteId(), userId, clock.instant());
		stock.moveToCart(quote.quoteId(), cartId, reservation);
		QuoteView returned = views.of(quotes.find(userId, quote.quoteId()).orElseThrow());
		chat.note(returned.quote(), ChatNotes.RETURNED);
		events.returnedToCart(returned.quote(), returned.branch().businessName());
		watchers.changed(returned.quote(), QuoteChange.RETURNED_TO_CART,
				quote.advisorId() == null && quote.status() == QuoteStatus.IN_REVIEW);
	}

	private Quote lockOpen(UUID userId, UUID quoteId, String detail) {
		Quote quote = quotes.lock(userId, quoteId).orElseThrow(MyQuotes::notFound);
		if (!quote.status().isOpen()) {
			throw new ApiException(HttpStatus.CONFLICT, "quote_closed", "La cotización ya terminó", detail)
				.with("quoteStatus", quote.status().name().toLowerCase(Locale.ROOT));
		}
		return quote;
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "quote_not_found", "No encontramos esa cotización",
				"No existe o no es de tu cuenta.");
	}

}
