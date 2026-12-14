package co.distrialdana.quotes.domain;

/** Los topes del carrito: cajas por presentación y productos distintos (12-ux-ui/cart.md, Q-015). */
public record CartLimits(int maxBoxes, int maxProducts) {

	/** El tope cuenta juntos el carrito y las cotizaciones abiertas: esto es lo que queda para el carrito. */
	public CartLimits minusQuoted(int boxesInQuotes) {
		return new CartLimits(Math.max(0, maxBoxes - boxesInQuotes), maxProducts);
	}

}
