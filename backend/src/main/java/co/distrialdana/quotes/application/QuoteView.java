package co.distrialdana.quotes.application;

import java.math.BigDecimal;
import java.util.List;

import co.distrialdana.quotes.application.CustomerBranches.BranchName;
import co.distrialdana.quotes.domain.Quote;

/**
 * Una cotización con el nombre de su sucursal y el de su asesor.
 *
 * @param advisorName solo el nombre; null si nadie la ha tomado o si es una fila de una lista
 * @param taxRate el porcentaje con que se cotizó; en revisión, el que se usará; null si terminó sin precios
 * @param order su pedido; null si no es pedido
 */
public record QuoteView(Quote quote, BranchName branch, String advisorName, BigDecimal taxRate,
		OrderStore.OrderRef order) {

	/** Una página de una lista. */
	public record Page(List<QuoteView> items, long total) {

		public Page {
			items = List.copyOf(items);
		}

	}

}
