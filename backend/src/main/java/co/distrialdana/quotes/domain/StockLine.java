package co.distrialdana.quotes.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Lo que el catálogo dice de una presentación del carrito.
 *
 * @param reservedBoxes las cajas que el carrito tiene apartadas y vigentes
 * @param reservedUntil hasta cuándo; null si no tiene
 * @param availableBoxes las de la agencia que nadie más tiene
 */
public record StockLine(UUID presentationId, String reference, String productSlug, String productName,
		String shortName, int unitsPerBox, String imageUrl, boolean visible, int reservedBoxes, Instant reservedUntil,
		int availableBoxes) {

	/** Sin agencia (null) todavía no se sabe si hay, así que no se dice que está agotado. */
	public LineStatus status(Integer agencyId) {
		if (!visible) {
			return LineStatus.UNAVAILABLE;
		}
		if (reservedBoxes > 0) {
			return LineStatus.RESERVED;
		}
		return agencyId != null && availableBoxes == 0 ? LineStatus.SOLD_OUT : LineStatus.NOT_RESERVED;
	}

	/** Hasta cuántas cajas puede poner: las suyas se respetan aunque el stock haya bajado, sin pasar del tope. */
	public int maxBoxes(CartLimits limits) {
		return visible ? Math.min(limits.maxBoxes(), Math.max(reservedBoxes, availableBoxes)) : 0;
	}

}
