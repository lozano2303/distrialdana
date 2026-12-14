package co.distrialdana.catalog.service;

/**
 * De qué stock se habla al consultar el catálogo (12-ux-ui/cart.md): el de una agencia o, sin ella, el de todas. Lo
 * agotado se dice siempre; las cajas, solo si {@code withBoxes}.
 */
public record StockScope(Integer agencyId, boolean withBoxes) {

	/** Sin sesión, o un cliente que no ha escogido sucursal: solo si no hay en ninguna agencia. */
	public static final StockScope PUBLIC = new StockScope(null, false);

	/** El personal interno sin agencia escogida: la suma de todas. */
	public static final StockScope ALL_AGENCIES = new StockScope(null, true);

	public static StockScope of(int agencyId) {
		return new StockScope(agencyId, true);
	}

}
