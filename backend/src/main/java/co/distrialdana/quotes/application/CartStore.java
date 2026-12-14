package co.distrialdana.quotes.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.Cart;

/** Los carritos guardados: uno por cuenta. */
@SecondaryPort
public interface CartStore {

	Optional<Cart> find(UUID userId);

	/**
	 * El carrito bloqueado hasta que termine la transacción; si no existía, lo crea vacío. Dos cambios del mismo carrito
	 * pasan uno después del otro.
	 */
	Cart lockOrCreate(UUID userId);

	/** Guarda los cambios y sube la versión. */
	void save(Cart cart, Instant now);

}
