package co.distrialdana.quotes.application;

import java.util.List;

import co.distrialdana.quotes.application.CustomerBranches.BranchName;
import co.distrialdana.quotes.domain.Quote;

/**
 * Una cotización con el nombre de su sucursal y el de su asesor.
 *
 * @param advisorName solo el nombre; null si nadie la ha tomado o si es una fila de una lista
 */
public record QuoteView(Quote quote, BranchName branch, String advisorName) {

	/** Una página de una lista. */
	public record Page(List<QuoteView> items, long total) {

		public Page {
			items = List.copyOf(items);
		}

	}

}
