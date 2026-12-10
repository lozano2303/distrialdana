import { useId, type ReactNode } from "react";
import { NavLink, Outlet, useMatch } from "react-router";

import { Button } from "../components/ui";
import { useSession } from "../session/SessionProvider";
import { useSignOut } from "../session/useSignOut";
import { usePageMeta } from "../layout/usePageMeta";
import styles from "./Account.module.css";

const SECTIONS = [
  { to: "/cuenta/datos", label: "Mis datos" },
  { to: "/cuenta/seguridad", label: "Seguridad" },
];

/** HU-SEC-004 y 12-ux-ui/navigation-map.md: /cuenta, con una ruta por sección. Mi negocio se ve en el mismo marco. */
export function AccountPage() {
  // El marco pone el título: si lo pusiera Mi negocio, este lo pisaría (los efectos del marco corren después)
  const business = useMatch("/mi-negocio");
  usePageMeta({ title: business ? "Mi negocio" : "Mi cuenta", noindex: true });
  const { session } = useSession();
  const signOut = useSignOut();
  const email = session.status === "authenticated" ? session.me.email : "";
  return (
    <div className={styles.page}>
      <header className={styles.top}>
        <h1>Mi cuenta</h1>
        <p className={styles.lead}>{email}</p>
      </header>
      <div className={styles.layout}>
        <nav className={styles.menu} aria-label="Secciones de mi cuenta">
          {SECTIONS.map((section) => (
            <NavLink key={section.to} to={section.to} className={styles.menuLink}>
              {section.label}
            </NavLink>
          ))}
          {/* El negocio tiene su propia ruta (12-ux-ui/navigation-map.md), dentro de este marco, solo para el cliente */}
          {session.status === "authenticated" && session.me.roles.includes("customer") && (
            <NavLink to="/mi-negocio" className={styles.menuLink}>
              Mi negocio
            </NavLink>
          )}
          <Button variant="ghost" className={styles.signOut} onClick={signOut}>
            Cerrar sesión
          </Button>
        </nav>
        <div className={styles.content}>
          <Outlet />
        </div>
      </div>
    </div>
  );
}

/** El recuadro de cada sección, con su título como encabezado. */
export function AccountSection({ title, lead, children }: { title: string; lead?: string; children: ReactNode }) {
  // Seguridad muestra varias secciones juntas: cada título con su propio id
  const titleId = useId();
  return (
    <section className={styles.panel} aria-labelledby={titleId}>
      <h2 id={titleId}>{title}</h2>
      {lead && <p className={styles.sectionLead}>{lead}</p>}
      {children}
    </section>
  );
}

/** Lo que ve quien entra solo con Google en las secciones que piden la contraseña. */
export function GoogleOnlyNotice() {
  return (
    <p className={styles.sectionLead}>
      Entras con Google, así que tu cuenta no tiene contraseña. Si quieres crear una, cierra la sesión y usa
      "¿Olvidaste tu contraseña?" en la pantalla de ingreso.
    </p>
  );
}

export const accountStyles = styles;
