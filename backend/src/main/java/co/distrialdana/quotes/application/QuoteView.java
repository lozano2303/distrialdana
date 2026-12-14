package co.distrialdana.quotes.application;

import java.util.List;

import co.distrialdana.quotes.application.CustomerBranches.BranchName;
import co.distrialdana.quotes.domain.Quote;

/** Una cotización con el nombre de su sucursal. */
public record QuoteView(Quote quote, BranchName branch) {

	/** Una página de Mis cotizaciones. */
	public record Page(List<QuoteView> items, long total) {

		public Page {
			items = List.copyOf(items);
		}

	}

}
