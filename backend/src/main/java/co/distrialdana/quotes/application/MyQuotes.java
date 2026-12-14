package co.distrialdana.quotes.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.quotes.application.CustomerBranches.BranchName;
import co.distrialdana.quotes.application.QuoteStore.NewItem;
import co.distrialdana.quotes.domain.Branch;
import co.distrialdana.quotes.domain.CancelMotive;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteActivity;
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

	/** Si la sucursal ya no está en el registro de la cuenta. */
	private static final BranchName UNKNOWN = new BranchName("", "", "");

	private final QuoteStore quotes;

	private final CustomerBranches branches;

	private final Stock stock;

	private final QuoteEvents events;

	private final Clock clock;

	private final QuoteLimits limits;

	MyQuotes(QuoteStore quotes, CustomerBranches branches, Stock stock, QuoteEvents events, Clock clock,
			@Value("${distrialdana.quotes.max-open}") int maxOpen,
			@Value("${distrialdana.quotes.max-cancellations-per-day}") int maxCancellations) {
		this.quotes = quotes;
		this.branches = branches;
		this.stock = stock;
		this.events = events;
		this.clock = clock;
		this.limits = new QuoteLimits(maxOpen, maxCancellations);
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
		Quote quote = quotes.create(userId, branch.customerId(), branch.agencyId(), items,
				now.atZone(COLOMBIA).getYear(), now);
		stock.moveToReview(cartId, quote.quoteId());
		QuoteView view = view(userId, quote);
		events.requested(quote, view.branch().businessName());
		return view;
	}

	@Transactional(readOnly = true)
	public QuoteView.Page list(UUID userId, QuoteStatus status, int page, int size) {
		List<Quote> found = quotes.list(userId, status, page, size);
		Map<UUID, BranchName> names = branches.names(userId,
				found.stream().map(Quote::customerId).collect(Collectors.toSet()));
		return new QuoteView.Page(
				found.stream()
					.map(quote -> new QuoteView(quote, names.getOrDefault(quote.customerId(), UNKNOWN)))
					.toList(),
				quotes.count(userId, status));
	}

	@Transactional(readOnly = true)
	public QuoteView see(UUID userId, UUID quoteId) {
		return view(userId, quotes.find(userId, quoteId).orElseThrow(MyQuotes::notFound));
	}

	/** La cancela mientras esté abierta y suelta sus cajas. No tiene sanción. {@code motive} null si no lo dijo. */
	@Transactional
	public QuoteView cancel(UUID userId, UUID quoteId, CancelMotive motive) {
		Quote quote = quotes.lock(userId, quoteId).orElseThrow(MyQuotes::notFound);
		if (!quote.status().isOpen()) {
			throw new ApiException(HttpStatus.CONFLICT, "quote_closed", "La cotización ya terminó",
					"Esta cotización ya no se puede cancelar.")
				.with("quoteStatus", quote.status().name().toLowerCase(Locale.ROOT));
		}
		quotes.cancelByCustomer(quoteId, userId, motive, clock.instant());
		stock.releaseQuote(quoteId);
		return view(userId, quotes.find(userId, quoteId).orElseThrow());
	}

	private QuoteView view(UUID userId, Quote quote) {
		return new QuoteView(quote, branches.names(userId, Set.of(quote.customerId()))
			.getOrDefault(quote.customerId(), UNKNOWN));
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "quote_not_found", "No encontramos esa cotización",
				"No existe o no es de tu cuenta.");
	}

}
