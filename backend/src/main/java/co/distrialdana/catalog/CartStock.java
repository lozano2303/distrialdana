package co.distrialdana.catalog;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import co.distrialdana.catalog.application.CartReservations;
import co.distrialdana.catalog.service.CatalogService;

/**
 * Lo que quotes puede pedirle al catálogo para un carrito: apartar cajas de una agencia y saber cómo se muestra cada
 * producto (ADR-012). Las reservas viven aquí porque bloquean el stock.
 */
@Service
public class CartStock {

	/**
	 * Una presentación vista desde un carrito.
	 *
	 * @param visible si todavía está en el catálogo
	 * @param reservedBoxes las cajas que el carrito tiene apartadas y vigentes; cero si ninguna
	 * @param reservedUntil hasta cuándo; null si no tiene ninguna
	 * @param availableBoxes las que podría tener en esa agencia, contando las suyas
	 */
	public record Line(UUID presentationId, String reference, String productSlug, String productName, String shortName,
			int unitsPerBox, String imageUrl, boolean visible, int reservedBoxes, Instant reservedUntil,
			int availableBoxes) {
	}

	private final CartReservations reservations;

	private final CatalogService catalog;

	CartStock(CartReservations reservations, CatalogService catalog) {
		this.reservations = reservations;
		this.catalog = catalog;
	}

	/**
	 * Aparta las cajas del carrito en esa agencia, dentro de la transacción de quien llama, que tiene que tener bloqueado
	 * su carrito. {@code changed} es lo que acaba de cambiar. Devuelve las cajas que quedaron de cada presentación que se
	 * revisó contra el stock.
	 */
	public Map<UUID, Integer> reserve(UUID cartId, UUID userId, int agencyId, Map<UUID, Integer> wanted,
			Set<UUID> changed, Duration duration) {
		return reservations
			.reserve(new CartReservations.Request(cartId, userId, agencyId, wanted, changed, duration));
	}

	/** Suelta todo lo del carrito. */
	public void release(UUID cartId) {
		reservations.release(cartId);
	}

	/** Suelta una presentación, sin renovar lo demás. */
	public void release(UUID cartId, UUID presentationId) {
		reservations.release(cartId, presentationId);
	}

	/** Lo del carrito pasa a la cotización: sigue apartado y ya no vence. */
	public void moveToReview(UUID cartId, UUID quoteId) {
		reservations.moveToReview(cartId, quoteId);
	}

	/** Lo de la cotización vuelve al carrito, apartado por {@code duration} (HU-QUO-005). */
	public void moveToCart(UUID quoteId, UUID cartId, Duration duration) {
		reservations.moveToCart(quoteId, cartId, duration);
	}

	/** La cotización se volvió pedido: sus cajas salen del stock (HU-QUO-004). */
	public void sellQuote(UUID quoteId) {
		reservations.sellQuote(quoteId);
	}

	/** Suelta lo de una cotización. */
	public void releaseQuote(UUID quoteId) {
		reservations.releaseQuote(quoteId);
	}

	/** Si la presentación está en el catálogo. */
	public boolean isVisible(UUID presentationId) {
		return !catalog.visiblePresentations(Set.of(presentationId)).isEmpty();
	}

	/** Cómo se ve cada presentación en ese carrito, para la agencia que lo atiende (null: todavía no hay). */
	public List<Line> lines(UUID cartId, Integer agencyId, Set<UUID> presentationIds) {
		return catalog.cartLines(cartId, agencyId, presentationIds);
	}

}
