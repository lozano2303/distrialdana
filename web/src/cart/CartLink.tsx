import { NavLink } from "react-router";

import styles from "./Cart.module.css";
import { useCart } from "./CartProvider";
import { boxesText } from "./queries";

/** El ícono del encabezado con el total de cajas. Solo para clientes. */
export function CartLink() {
  const { state } = useCart();
  const boxes = state?.cart.totalBoxes ?? 0;
  return (
    <NavLink to="/carrito" className={styles.cartLink} aria-label={boxes > 0 ? `Carrito, ${boxesText(boxes)}` : "Carrito"} title="Carrito">
      <svg width={22} height={22} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
        <circle cx="9" cy="20" r="1.5" />
        <circle cx="18" cy="20" r="1.5" />
        <path d="M2 3h3l2.6 12.4a1.5 1.5 0 0 0 1.5 1.1h8.6a1.5 1.5 0 0 0 1.5-1.2L21 7H6" />
      </svg>
      {boxes > 0 && (
        <span className={styles.cartCount} aria-hidden="true">
          {boxes > 999 ? "999+" : boxes}
        </span>
      )}
    </NavLink>
  );
}
