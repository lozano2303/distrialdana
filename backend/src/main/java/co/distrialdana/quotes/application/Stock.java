package co.distrialdana.quotes.application;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.StockLine;

/** El stock y las reservas, que son de catalog (ADR-012). */
@SecondaryPort
public interface Stock {

	/**
	 * Aparta las cajas del carrito en la agencia y renueva todo su vencimiento. Con la reserva vigente solo revisa
	 * {@code changed}; si no, todo.
	 *
	 * @return las cajas que quedaron de cada presentación revisada
	 */
	Map<UUID, Integer> reserve(UUID cartId, UUID userId, int agencyId, Map<UUID, Integer> wanted, Set<UUID> changed,
			Duration duration);

	void release(UUID cartId);

	void release(UUID cartId, UUID presentationId);

	/** Lo del carrito pasa a la cotización: sigue apartado y ya no vence. */
	void moveToReview(UUID cartId, UUID quoteId);

	void releaseQuote(UUID quoteId);

	/** Lo de la cotización vuelve al carrito: sigue apartado y vence en {@code duration}, como al armarlo (HU-QUO-005). */
	void moveToCart(UUID quoteId, UUID cartId, Duration duration);

	/** La cotización se volvió pedido: sus cajas apartadas salen del stock. */
	void sellQuote(UUID quoteId);

	boolean isInCatalog(UUID presentationId);

	/** @param agencyId null si todavía no hay sucursal */
	List<StockLine> lines(UUID cartId, Integer agencyId, Set<UUID> presentationIds);

}
