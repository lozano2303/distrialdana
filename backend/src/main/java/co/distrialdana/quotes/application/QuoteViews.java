package co.distrialdana.quotes.application;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import co.distrialdana.quotes.application.CustomerBranches.BranchName;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteStatus;

/** Les pone a las cotizaciones el nombre de su sucursal y el de su asesor. */
@Component
class QuoteViews {

	/** Si la sucursal ya no está en el registro de la cuenta. */
	private static final BranchName UNKNOWN = new BranchName("", "", "");

	private final CustomerBranches branches;

	private final Advisors advisors;

	private final OrderStore orders;

	/** El porcentaje de IVA de la configuración, el que se usa al cotizar. */
	private final BigDecimal taxRate;

	QuoteViews(CustomerBranches branches, Advisors advisors, OrderStore orders,
			@Value("${distrialdana.quotes.tax-rate}") BigDecimal taxRate) {
		this.branches = branches;
		this.advisors = advisors;
		this.orders = orders;
		this.taxRate = taxRate;
	}

	QuoteView of(Quote quote) {
		return new QuoteView(quote, names(List.of(quote)).getOrDefault(quote.customerId(), UNKNOWN),
				quote.advisorId() == null ? null : advisors.firstName(quote.advisorId()), taxRate(quote),
				orderOf(List.of(quote)).get(quote.quoteId()));
	}

	/** Las filas de una lista van sin el nombre del asesor. */
	QuoteView.Page page(List<Quote> quotes, long total) {
		Map<UUID, BranchName> names = names(quotes);
		Map<UUID, OrderStore.OrderRef> ordered = orderOf(quotes);
		return new QuoteView.Page(quotes.stream()
			.map(quote -> new QuoteView(quote, names.getOrDefault(quote.customerId(), UNKNOWN), null, taxRate(quote),
					ordered.get(quote.quoteId())))
			.toList(), total);
	}

	/** Solo las que ya son pedido lo buscan. */
	private Map<UUID, OrderStore.OrderRef> orderOf(List<Quote> quotes) {
		List<UUID> ordered = quotes.stream()
			.filter(quote -> quote.status() == QuoteStatus.ORDERED)
			.map(Quote::quoteId)
			.toList();
		return ordered.isEmpty() ? Map.of() : orders.ofQuotes(ordered);
	}

	private BigDecimal taxRate(Quote quote) {
		if (quote.amounts() != null) {
			return quote.amounts().taxRate();
		}
		return quote.status() == QuoteStatus.IN_REVIEW ? taxRate : null;
	}

	/** Las sucursales son de la cuenta que envió cada cotización. */
	private Map<UUID, BranchName> names(List<Quote> quotes) {
		Map<UUID, BranchName> names = new HashMap<>();
		quotes.stream()
			.collect(Collectors.groupingBy(Quote::requestedBy,
					Collectors.mapping(Quote::customerId, Collectors.toSet())))
			.forEach((owner, customers) -> names.putAll(branches.names(owner, Set.copyOf(customers))));
		return names;
	}

}
