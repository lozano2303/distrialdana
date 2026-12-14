package co.distrialdana.quotes.domain;

/** Los topes del carrito: cajas por presentación y productos distintos (12-ux-ui/cart.md, Q-015). */
public record CartLimits(int maxBoxes, int maxProducts) {
}
