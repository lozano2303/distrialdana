package co.distrialdana.quotes.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Dónde se entrega el pedido (12-ux-ui/quote-confirm.md#c1-confirmar). En la sucursal de la cotización, o en otra
 * dirección que el asesor confirma.
 *
 * @param address solo en otra dirección, igual que {@code municipalityId} y {@code note}
 * @param confirmedBy el asesor que confirmó la otra dirección; null mientras no la confirma, igual que
 *     {@code confirmedAt}
 */
public record Delivery(boolean otherAddress, String address, Integer municipalityId, String note, UUID confirmedBy,
		Instant confirmedAt) {

	/** A la dirección de la sucursal. */
	public static Delivery toTheBranch() {
		return new Delivery(false, null, null, null, null, null);
	}

	/** A otra dirección, sin confirmar. */
	public static Delivery elsewhere(String address, int municipalityId, String note) {
		return new Delivery(true, address, municipalityId, note, null, null);
	}

	/** La sucursal ya está registrada; la otra dirección, cuando el asesor la confirma. */
	public boolean isConfirmed() {
		return !otherAddress || confirmedAt != null;
	}

}
