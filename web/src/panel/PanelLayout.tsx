import { useQuery } from "@tanstack/react-query";
import { Link, NavLink, Outlet } from "react-router";

import { useSession } from "../session/SessionProvider";
import { canSeeQuotes, sectionsFor } from "./access";
import { listQuery } from "./quotes/queries";
import { usePageMeta } from "../layout/usePageMeta";
import styles from "./Panel.module.css";

/** El marco del panel interno: el menú lateral solo muestra lo que el rol puede usar. */
export function PanelLayout() {
  usePageMeta({ title: "Panel", noindex: true });
  const { session } = useSession();
  const sections = session.status === "authenticated" ? sectionsFor(session.me) : [];
  return (
    <div className={styles.layout}>
      <nav className={styles.menu} aria-label="Secciones del panel">
        <NavLink to="/panel" end className={styles.menuLink}>
          Inicio
        </NavLink>
        {sections.map((section) => (
          <NavLink key={section.to} to={`/panel/${section.to}`} end={section.end} className={styles.menuLink}>
            {section.label}
          </NavLink>
        ))}
      </nav>
      <div className={styles.content}>
        <Outlet />
      </div>
    </div>
  );
}

export function PanelHome() {
  const { session } = useSession();
  if (session.status !== "authenticated") return null;
  const sections = sectionsFor(session.me);
  return (
    <>
      <h1>Panel</h1>
      {sections.length === 0 ? (
        <p className={styles.muted}>
          Todavía no hay secciones para tus roles. Irán apareciendo a medida que estén listas (cotizaciones, clientes,
          mercadeo y compras).
        </p>
      ) : (
        <ul className={styles.cards}>
          {sections.map((section) => (
            <li key={section.to}>
              <Link to={`/panel/${section.to}`} className={styles.card}>
                <h2>{section.label}</h2>
                <p>{section.description}</p>
                {section.to === "cotizaciones" && canSeeQuotes(session.me) && <PendingCount />}
              </Link>
            </li>
          ))}
        </ul>
      )}
    </>
  );
}

/** Cuántas solicitudes esperan a que alguien las tome (12-ux-ui/quote-pricing.md, P1). */
function PendingCount() {
  const pending = useQuery(listQuery("pending", 1));
  if (!pending.data) return null;
  const count = pending.data.page.totalElements;
  return <strong className={styles.count}>{count === 1 ? "1 pendiente" : `${count} pendientes`}</strong>;
}

export const panelStyles = styles;
