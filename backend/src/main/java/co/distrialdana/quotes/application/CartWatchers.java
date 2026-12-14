package co.distrialdana.quotes.application;

import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Las demás pestañas y equipos del dueño de un carrito (12-ux-ui/cart.md#en-vivo). */
@SecondaryPort
public interface CartWatchers {

	/** Su carrito quedó en esa versión. Se avisa solo si la transacción se confirma. */
	void changed(UUID userId, long version);

}
