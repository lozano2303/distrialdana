package co.distrialdana.quotes.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.quotes.domain.AdvisorCancelReason;
import co.distrialdana.quotes.domain.ChatNotes;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteChange;
import co.distrialdana.quotes.domain.QuotePricing;
import co.distrialdana.quotes.domain.QuotePricing.PriceLine;
import co.distrialdana.quotes.domain.QuotePricing.PricesRejected;
import co.distrialdana.quotes.domain.QuoteStatus;

/**
 * Las cotizaciones del personal (HU-QUO-003, 12-ux-ui/quote-pricing.md): las pendientes de la agencia, tomar una,
 * devolverla a pendientes, ponerle precios y cancelarla si el cliente no contesta (HU-QUO-014). El asesor sin agencia
 * atiende todas (Q-054); el administrador solo mira. Quien llama ya revisó el rol.
 */
@Service
@PrimaryPort
public class AdvisorQuotes {

	/** Corridos, no en horario laboral (por confirmar). */
	static final Duration CUSTOMER_INACTIVE = Duration.ofMinutes(15);

	private final QuoteStore quotes;

	private final QuoteViews views;

	private final Advisors advisors;

	private final QuoteEvents events;

	private final QuoteWatchers watchers;

	private final Clock clock;

	private final QuoteDeadlines deadlines;

	private final QuoteChat chat;

	private final QuoteMessages messages;

	private final Stock stock;

	private final BigDecimal taxRate;

	AdvisorQuotes(QuoteStore quotes, QuoteViews views, Advisors advisors, QuoteEvents events, QuoteWatchers watchers,
			Clock clock, QuoteDeadlines deadlines, QuoteChat chat, QuoteMessages messages, Stock stock,
			@Value("${distrialdana.quotes.tax-rate}") BigDecimal taxRate) {
		this.quotes = quotes;
		this.views = views;
		this.advisors = advisors;
		this.events = events;
		this.watchers = watchers;
		this.clock = clock;
		this.deadlines = deadlines;
		this.chat = chat;
		this.messages = messages;
		this.stock = stock;
		this.taxRate = taxRate;
	}

	/** Las que nadie ha tomado, la más vieja primero. El administrador ve las de todas las agencias. */
	@Transactional(readOnly = true)
	public QuoteView.Page pending(UUID userId, boolean admin, int page, int size) {
		Integer agencyId = admin ? null : agencyOrAll(userId);
		return views.page(quotes.pending(agencyId, page, size), quotes.countPending(agencyId));
	}

	/** Las que tomó: primero las que le falta cotizar. */
	@Transactional(readOnly = true)
	public QuoteView.Page mine(UUID advisorId, int page, int size) {
		return views.page(quotes.takenBy(advisorId, page, size), quotes.countTakenBy(advisorId));
	}

	/** Una de su agencia; el administrador, cualquiera. */
	@Transactional(readOnly = true)
	public QuoteView see(UUID userId, boolean admin, UUID quoteId) {
		Quote quote = quotes.findAny(quoteId).orElseThrow(AdvisorQuotes::notFound);
		if (!admin && !servesAgency(userId, quote.agencyId()) && !quote.isTakenBy(userId)) {
			throw notFound();
		}
		return views.of(quote);
	}

	/** Si esa persona puede mirar la cotización en vivo: el cliente que la envió o el asesor que la tomó. */
	@Transactional(readOnly = true)
	public boolean canWatch(UUID userId, UUID quoteId) {
		return quotes.findAny(quoteId)
			.filter(quote -> userId.equals(quote.requestedBy()) || quote.isTakenBy(userId))
			.isPresent();
	}

	/** A quiénes se les cuenta en vivo que cambiaron las pendientes de esa agencia. */
	@Transactional(readOnly = true)
	public Set<UUID> watchingRequestsOf(int agencyId) {
		return advisors.watchingRequestsOf(agencyId);
	}

	/** La toma para él. Si ya era suya, no cambia nada. */
	@Transactional
	public QuoteView take(UUID advisorId, UUID quoteId) {
		Quote quote = quotes.lockAny(quoteId).orElseThrow(AdvisorQuotes::notFound);
		if (!servesAgency(advisorId, quote.agencyId())) {
			throw new ApiException(HttpStatus.FORBIDDEN, "quote_other_agency", "Es de otra agencia",
					"Esta solicitud la atiende otra agencia.");
		}
		requireInReview(quote);
		if (quote.isTakenBy(advisorId)) {
			return views.of(quote);
		}
		if (quote.advisorId() != null) {
			throw new ApiException(HttpStatus.CONFLICT, "quote_already_taken", "Ya la tomó otro asesor",
					"Otro asesor tomó esta solicitud primero.")
				.with("advisorName", advisors.firstName(quote.advisorId()))
				.with("quoteStatus", code(quote.status()));
		}
		quotes.take(quoteId, advisorId, null, clock.instant());
		Quote taken = quotes.findAny(quoteId).orElseThrow();
		chat.note(taken, ChatNotes.TAKEN);
		events.taken(taken);
		watchers.changed(taken, QuoteChange.TAKEN, true);
		return views.of(taken);
	}

	/** La devuelve a pendientes, mientras no tenga precios. */
	@Transactional
	public QuoteView release(UUID advisorId, UUID quoteId) {
		mineToChange(advisorId, quoteId);
		quotes.release(quoteId, advisorId, clock.instant());
		QuoteView released = views.of(quotes.findAny(quoteId).orElseThrow());
		chat.note(released.quote(), ChatNotes.RELEASED);
		events.released(released.quote(), released.branch().businessName(), advisorId);
		watchers.changed(released.quote(), QuoteChange.RELEASED, false);
		return released;
	}

	/**
	 * Le pone precios: uno por renglón, en pesos enteros y sin IVA. La plataforma calcula los montos con el IVA de la
	 * configuración. Las cajas siguen apartadas.
	 */
	@Transactional
	public QuoteView price(UUID advisorId, UUID quoteId, String ifMatch, List<PriceLine> lines) {
		Quote quote = mineToChange(advisorId, quoteId);
		requireVersion(quote, ifMatch);
		QuotePricing.Priced priced;
		try {
			priced = QuotePricing.price(quote.items(), lines, taxRate);
		}
		catch (PricesRejected rejected) {
			throw invalidPrices(rejected.getMessage());
		}
		Instant now = clock.instant();
		quotes.price(quoteId, advisorId, priced, now);
		deadlines.startOffer(quote, now);
		Quote done = quotes.findAny(quoteId).orElseThrow();
		chat.note(done, ChatNotes.PRICED);
		events.priced(done);
		watchers.changed(done, QuoteChange.PRICED, false);
		return views.of(done);
	}

	/**
	 * La cancela porque el cliente no le contesta (HU-QUO-014), 15 minutos después de su primer mensaje sin contestar. Las
	 * cajas quedan libres y se le avisa al cliente. {@code note} null si no escribió nada.
	 */
	@Transactional
	public QuoteView cancel(UUID advisorId, UUID quoteId, AdvisorCancelReason reason, String note) {
		Quote quote = quotes.lockAny(quoteId).orElseThrow(AdvisorQuotes::notFound);
		if (!quote.isTakenBy(advisorId)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "No la tomaste tú",
					"Solo el asesor que la tomó puede cancelarla.");
		}
		requireOpen(quote);
		Instant now = clock.instant();
		requireInactiveCustomer(quote, now);
		quotes.cancelByAdvisor(quoteId, advisorId, reason, now);
		stock.releaseQuote(quoteId);
		QuoteView cancelled = views.of(quotes.findAny(quoteId).orElseThrow());
		chat.note(cancelled.quote(), ChatNotes.cancelled(reason.code()));
		events.cancelledByAdvisor(cancelled.quote(), cancelled.branch().businessName(), reason, note);
		watchers.changed(cancelled.quote(), QuoteChange.CANCELLED, false);
		return cancelled;
	}

	/** Desde que la tomó: mientras estuvo en pendientes, el cliente no podía contestar. */
	private void requireInactiveCustomer(Quote quote, Instant now) {
		Instant cancellableAt = messages.unansweredSince(quote.quoteId(), quote.advisorId(), quote.takenAt())
			.orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "customer_not_asked", "No hay un mensaje sin contestar",
					"Escríbele al cliente por el chat. Si no responde, podrás cancelarla 15 minutos después."))
			.plus(CUSTOMER_INACTIVE);
		if (now.isBefore(cancellableAt)) {
			throw new ApiException(HttpStatus.CONFLICT, "customer_not_inactive", "Todavía puede responder",
					"Dale 15 minutos al cliente para contestar tu mensaje.")
				.with("cancellableAt", cancellableAt);
		}
	}

	/** Para los precios que ni siquiera son números. */
	public static ApiException invalidPrices(String detail) {
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_prices", "Revisa los precios", detail);
	}

	/** Bloqueada, en revisión y tomada por él. */
	private Quote mineToChange(UUID advisorId, UUID quoteId) {
		Quote quote = quotes.lockAny(quoteId).orElseThrow(AdvisorQuotes::notFound);
		if (!quote.isTakenBy(advisorId) && !servesAgency(advisorId, quote.agencyId())) {
			throw notYours();
		}
		requireInReview(quote);
		if (!quote.isTakenBy(advisorId)) {
			throw notYours();
		}
		return quote;
	}

	private static void requireOpen(Quote quote) {
		if (!quote.status().isOpen()) {
			throw new ApiException(HttpStatus.CONFLICT, "quote_closed", "La cotización ya terminó",
					"El cliente la canceló o ya terminó.")
				.with("quoteStatus", code(quote.status()));
		}
	}

	private static void requireInReview(Quote quote) {
		requireOpen(quote);
		if (quote.status() != QuoteStatus.IN_REVIEW) {
			throw new ApiException(HttpStatus.CONFLICT, "quote_not_in_review", "Ya tiene precios",
					"Esta cotización ya se envió con precios y no se puede cambiar.")
				.with("quoteStatus", code(quote.status()));
		}
	}

	private static void requireVersion(Quote quote, String ifMatch) {
		if (ifMatch == null || ifMatch.isBlank()) {
			throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "precondition_required", "Falta el If-Match",
					"Envía el encabezado If-Match con el ETag de la cotización.");
		}
		String tag = ifMatch.strip();
		if (tag.startsWith("W/")) {
			tag = tag.substring(2);
		}
		if (!tag.equals("\"" + quote.version() + "\"")) {
			throw new ApiException(HttpStatus.PRECONDITION_FAILED, "precondition_failed", "La cotización cambió",
					"Cambió mientras escribías. Vuelve a cargarla e inténtalo de nuevo.");
		}
	}

	private boolean servesAgency(UUID userId, int agencyId) {
		Integer own = agencyOrAll(userId);
		return own == null || own == agencyId;
	}

	/** Null si no tiene agencia, y entonces atiende todas. */
	private Integer agencyOrAll(UUID userId) {
		OptionalInt agency = advisors.agencyOf(userId);
		return agency.isPresent() ? agency.getAsInt() : null;
	}

	private static String code(QuoteStatus status) {
		return status.name().toLowerCase(Locale.ROOT);
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "quote_not_found", "No encontramos esa cotización",
				"No existe o es de otra agencia.");
	}

	private static ApiException notYours() {
		return new ApiException(HttpStatus.FORBIDDEN, "quote_not_yours", "No la tomaste tú",
				"Solo el asesor que la tomó puede cambiarla.");
	}

}
