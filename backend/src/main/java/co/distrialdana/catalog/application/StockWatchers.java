package co.distrialdana.catalog.application;

import java.util.Collection;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.catalog.domain.StockItem;

/** Quienes están mirando las cajas de una agencia (12-ux-ui/cart.md#en-vivo). */
@SecondaryPort
public interface StockWatchers {

	/** Cambiaron las cajas disponibles. Se avisa solo si la transacción se confirma. */
	void changed(Collection<StockItem> items);

}
