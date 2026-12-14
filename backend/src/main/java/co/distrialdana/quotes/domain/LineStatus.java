package co.distrialdana.quotes.domain;

/** Cómo está cada producto del carrito (12-ux-ui/cart.md). */
public enum LineStatus {

	/** Con cajas apartadas. */
	RESERVED,
	/** La reserva venció y hay cajas. */
	NOT_RESERVED,
	/** No queda ninguna en la agencia. */
	SOLD_OUT,
	/** Salió del catálogo. */
	UNAVAILABLE;

	/** Si sus cajas cuentan en el total. */
	public boolean counts() {
		return this == RESERVED || this == NOT_RESERVED;
	}

}
