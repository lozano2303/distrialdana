package co.distrialdana.catalog.application;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.catalog.domain.CartHold;
import co.distrialdana.catalog.domain.StockItem;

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

	/** Suelta todo lo del carrito, vencido o no, y devuelve qué tenía. */
	List<StockItem> release(UUID cartId);

	List<StockItem> release(UUID cartId, UUID presentationId);

	/** Lo del carrito pasa a la cotización: queda en revisión, sin vencimiento. */
	void moveToReview(UUID cartId, UUID quoteId, Instant now);

	/** Lo de la cotización vuelve al carrito, que vence en {@code expiresAt}. */
	void moveToCart(UUID quoteId, UUID cartId, Instant expiresAt, Instant now);

	/** Suelta todo lo de la cotización y devuelve qué tenía. */
	List<StockItem> releaseQuote(UUID quoteId);

	/** Las cajas apartadas de la cotización salen del stock de su agencia y se borran sus reservas. */
	void sellQuote(UUID quoteId, Instant now);

	/** Borra reservas de carrito vencidas y devuelve de qué eran. Salta las que otra transacción está cambiando. */
	List<StockItem> deleteExpired(Instant now);

}
