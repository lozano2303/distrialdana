package co.distrialdana.quotes.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.quotes.application.QuoteStore.Due;
import co.distrialdana.quotes.domain.ChatNotes;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteChange;
import co.distrialdana.quotes.domain.QuoteStatus;
import co.distrialdana.quotes.domain.WorkingHours;

/**
 * Los plazos de las cotizaciones en horario laboral (HU-QUO-013 y HU-QUO-015, 12-ux-ui/quote-deadlines.md). Al enviar
 * corren los del asesor; al cotizar, esos se detienen y corren los del cliente. El worker los revisa cada minuto.
 */
@Service
@PrimaryPort
public class QuoteDeadlines {

	static final Duration FIRST_REMINDER = Duration.ofMinutes(15);

	static final Duration SECOND_REMINDER = Duration.ofMinutes(60);

	static final Duration REVIEW = Duration.ofMinutes(120);

	static final Duration OFFER_REMINDER = Duration.ofMinutes(60);

	static final Duration OFFER = Duration.ofMinutes(120);

	private final QuoteStore quotes;

	private final BusinessCalendar calendar;

	private final QuoteViews views;

	private final Stock stock;

	private final QuoteEvents events;

	private final QuoteWatchers watchers;

	private final Clock clock;

	private final TransactionTemplate transaction;

	private final QuoteChat chat;

	QuoteDeadlines(QuoteStore quotes, BusinessCalendar calendar, QuoteViews views, Stock stock, QuoteEvents events,
			QuoteWatchers watchers, Clock clock, PlatformTransactionManager transactions, QuoteChat chat) {
		this.quotes = quotes;
		this.calendar = calendar;
		this.views = views;
		this.stock = stock;
		this.events = events;
		this.watchers = watchers;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactions);
		this.chat = chat;
	}

	/** Al enviarla: el primer recordatorio y el vencimiento del asesor. Quien llama tiene la transacción. */
	Quote startReview(Quote quote, Instant from) {
		WorkingHours hours = calendar.of(quote.agencyId());
		quotes.startReview(quote.quoteId(), hours.after(from, FIRST_REMINDER), hours.after(from, REVIEW));
		return quotes.findAny(quote.quoteId()).orElseThrow();
	}

	/** Al cotizarla: se detienen los del asesor y corren los del cliente. Quien llama tiene la transacción. */
	void startOffer(Quote quote, Instant from) {
		WorkingHours hours = calendar.of(quote.agencyId());
		quotes.startOffer(quote.quoteId(), hours.after(from, OFFER_REMINDER), hours.after(from, OFFER));
	}

	/**
	 * Primero pone plazos a las que no tienen, después vence y al final recuerda: si el worker estuvo caído, no manda
	 * recordatorios de las que ya vencieron. Cada cotización va en su propia transacción.
	 */
	public void run() {
		while (inTransaction(this::fillNext)) {
			// Sigue hasta que no quede ninguna
		}
		while (inTransaction(() -> expireNext(Due.REVIEW_EXPIRY))) {
			// Ídem
		}
		while (inTransaction(() -> expireNext(Due.OFFER_EXPIRY))) {
			// Ídem
		}
		while (inTransaction(this::remindAdvisorsNext)) {
			// Ídem
		}
		while (inTransaction(this::remindCustomerNext)) {
			// Ídem
		}
	}

	private boolean inTransaction(Supplier<Boolean> step) {
		return Boolean.TRUE.equals(transaction.execute(status -> step.get()));
	}

	/** Las de antes del despliegue: cuentan desde ahora. */
	private boolean fillNext() {
		Optional<Quote> found = quotes.lockWithoutDeadlines();
		found.ifPresent(quote -> {
			if (quote.status() == QuoteStatus.IN_REVIEW) {
				startReview(quote, clock.instant());
			}
			else {
				startOffer(quote, clock.instant());
			}
		});
		return found.isPresent();
	}

	private boolean expireNext(Due due) {
		Instant now = clock.instant();
		Optional<Quote> found = quotes.lockDue(due, now);
		if (found.isEmpty()) {
			return false;
		}
		Quote quote = found.get();
		boolean review = due == Due.REVIEW_EXPIRY;
		if (quote.status() != (review ? QuoteStatus.IN_REVIEW : QuoteStatus.PRICED)) {
			quotes.stopDeadlines(quote.quoteId());
			return true;
		}
		quotes.expire(quote.quoteId(), review ? "review_expired" : "customer_no_response",
				review ? "Venció sin precios" : "Venció sin respuesta del cliente", now);
		stock.releaseQuote(quote.quoteId());
		Quote expired = quotes.findAny(quote.quoteId()).orElseThrow();
		String businessName = views.of(expired).branch().businessName();
		chat.note(expired, ChatNotes.EXPIRED);
		if (review) {
			events.reviewExpired(expired, businessName);
		}
		else {
			events.offerExpired(expired, businessName);
		}
		watchers.changed(expired, QuoteChange.CANCELLED, review && quote.advisorId() == null);
		return true;
	}

	/** El de 15 minutos deja programado el de 1 hora: 45 minutos hábiles después del primero. */
	private boolean remindAdvisorsNext() {
		Optional<Quote> found = quotes.lockDue(Due.REVIEW_REMINDER, clock.instant());
		if (found.isEmpty()) {
			return false;
		}
		Quote quote = found.get();
		UUID quoteId = quote.quoteId();
		if (quote.status() != QuoteStatus.IN_REVIEW) {
			quotes.stopDeadlines(quoteId);
			return true;
		}
		Instant remindedAt = quote.deadlines().nextReminderAt();
		int reminder = quote.deadlines().remindersSent() + 1;
		Instant next = reminder == 1
				? calendar.of(quote.agencyId()).after(remindedAt, SECOND_REMINDER.minus(FIRST_REMINDER)) : null;
		quotes.reminded(quoteId, next);
		events.reviewOverdue(quote, views.of(quote).branch().businessName(), reminder, remindedAt);
		return true;
	}

	private boolean remindCustomerNext() {
		Optional<Quote> found = quotes.lockDue(Due.OFFER_REMINDER, clock.instant());
		if (found.isEmpty()) {
			return false;
		}
		Quote quote = found.get();
		if (quote.status() != QuoteStatus.PRICED) {
			quotes.stopDeadlines(quote.quoteId());
			return true;
		}
		quotes.offerReminded(quote.quoteId());
		events.offerOverdue(quote, quote.deadlines().offerReminderAt());
		return true;
	}

}
