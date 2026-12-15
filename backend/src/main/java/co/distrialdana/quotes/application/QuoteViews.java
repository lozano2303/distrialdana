package co.distrialdana.quotes.application;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import co.distrialdana.quotes.application.CustomerBranches.BranchName;
import co.distrialdana.quotes.domain.Quote;

/** Les pone a las cotizaciones el nombre de su sucursal y el de su asesor. */
@Component
class QuoteViews {

	/** Si la sucursal ya no está en el registro de la cuenta. */
	private static final BranchName UNKNOWN = new BranchName("", "", "");

	private final CustomerBranches branches;

	private final Advisors advisors;

	QuoteViews(CustomerBranches branches, Advisors advisors) {
		this.branches = branches;
		this.advisors = advisors;
	}

	QuoteView of(Quote quote) {
		return new QuoteView(quote, names(List.of(quote)).getOrDefault(quote.customerId(), UNKNOWN),
				quote.advisorId() == null ? null : advisors.firstName(quote.advisorId()));
	}

	/** Las filas de una lista van sin el nombre del asesor. */
	QuoteView.Page page(List<Quote> quotes, long total) {
		Map<UUID, BranchName> names = names(quotes);
		return new QuoteView.Page(quotes.stream()
			.map(quote -> new QuoteView(quote, names.getOrDefault(quote.customerId(), UNKNOWN), null))
			.toList(), total);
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
