package co.distrialdana.catalog.application;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.catalog.domain.CartHold;

/** El stock de cada agencia y sus reservas, guardados. */
@SecondaryPort
public interface ReservationStore {

	/** Lo que tiene apartado el carrito, vencido o no. Vacío si no tiene nada. */
	Optional<CartHold> held(UUID cartId);

	/** De esas presentaciones, las que el público ve en el catálogo. */
	Set<UUID> visible(Set<UUID> presentationIds);

	/** Bloquea el stock de esas presentaciones en la agencia hasta que termine la transacción, siempre en el mismo orden. */
	void lockStock(int agencyId, Set<UUID> presentationIds);

	/** Las cajas de la agencia menos lo que tienen los demás: lo del propio carrito no resta. Puede dar negativo. */
	Map<UUID, Integer> availableFor(UUID cartId, int agencyId, Set<UUID> presentationIds, Instant now);

	/** Deja al carrito exactamente con esas cajas apartadas, todas con el mismo vencimiento. */
	void replace(UUID cartId, UUID userId, CartHold hold, Instant now);

	void release(UUID cartId);

	void release(UUID cartId, UUID presentationId);

	/** Borra reservas de carrito vencidas y devuelve cuántas. Salta las que otra transacción está cambiando. */
	int deleteExpired(Instant now);

}
