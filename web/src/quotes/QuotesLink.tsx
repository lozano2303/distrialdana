import { NavLink } from "react-router";

import styles from "../cart/Cart.module.css";

/** El enlace del encabezado a Mis cotizaciones, junto al carrito. Solo para clientes. */
export function QuotesLink() {
  return (
    <NavLink to="/cotizaciones" className={styles.cartLink} aria-label="Mis cotizaciones" title="Mis cotizaciones">
      <svg width={22} height={22} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
        <path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z" />
        <path d="M14 3v5h5M9 13h6M9 17h4" />
      </svg>
    </NavLink>
  );
}
