import { useCallback, useRef, useState, type KeyboardEvent } from "react";
import { Link, NavLink, Outlet, useLocation, useNavigate } from "react-router";

import logoDark from "../assets/logo-oscuro.webp";
import logo from "../assets/logo.webp";
import { CartLink } from "../cart/CartLink";
import { CartProvider } from "../cart/CartProvider";
import { QuotesLink } from "../quotes/QuotesLink";
import { Button } from "../components/ui";
import { NotificationBell } from "../notifications/NotificationBell";
import { useRealtime } from "../notifications/useRealtime";
import { canUsePanel, isCustomer } from "../panel/access";
import { endedNotice } from "../session/endedNotice";
import { useSession } from "../session/SessionProvider";
import { useSignOut } from "../session/useSignOut";
import styles from "./Layout.module.css";
import { SiteFooter } from "./SiteFooter";
import { WhatsAppButton } from "./WhatsAppButton";
import { applyTheme, LABEL, readTheme, shownTheme, toggledTheme, type Theme, type ThemeChoice } from "./theme";

// El catálogo y las páginas de la empresa: van en el encabezado (en computador) y siempre en el pie
const SITE_LINKS = [
  { to: "/catalogo", label: "Catálogo" },
  { to: "/nosotros", label: "Nosotros" },
  { to: "/contacto", label: "Contacto" },
];

/** El marco de todas las pantallas: encabezado con el logo, la campana y la sesión, y el pie. */
export function Layout() {
  const { session } = useSession();
  const [theme, setTheme] = useState<ThemeChoice>(readTheme);
  const authenticated = session.status === "authenticated";
  // Si el servidor cierra la sesión en vivo (4003 o 4004), se avisa aunque esté en una página pública como el
  // catálogo; las que piden sesión ya lo hacen con RequireSession
  const navigate = useNavigate();
  const onSessionEnded = useCallback(() => {
    if (window.location.pathname === "/ingresar") return;
    navigate("/ingresar", { replace: true, state: endedNotice() });
  }, [navigate]);
  const realtime = useRealtime(authenticated, onSessionEnded);

  // D1 de las pruebas E2E: el del sistema solo la primera vez; el botón cambia entre claro y oscuro
  const shown = shownTheme(theme);
  const toggleTheme = () => {
    const next = toggledTheme(theme);
    applyTheme(next);
    setTheme(next);
  };

  const signOut = useSignOut();

  // Menú del celular: queda abierto solo en la página donde se abrió, así se cierra solo al navegar
  const { pathname } = useLocation();
  const [menuOpenAt, setMenuOpenAt] = useState<string | null>(null);
  const menuOpen = menuOpenAt === pathname;
  const menuButton = useRef<HTMLButtonElement>(null);
  const closeMenu = () => setMenuOpenAt(null);
  const onHeaderKeyDown = (event: KeyboardEvent<HTMLElement>) => {
    if (event.key !== "Escape" || !menuOpen) return;
    closeMenu();
    menuButton.current?.focus();
  };

  return (
    <CartProvider>
    <div className={styles.shell}>
      <a className={styles.skip} href="#contenido">
        Ir al contenido
      </a>
      <header className={styles.header} onKeyDown={onHeaderKeyDown}>
        <div className={styles.headerInner}>
          <Link to="/" className={styles.brand} aria-label="Distrialdana, inicio">
            <img src={logo} alt="" className={styles.logoLight} width={180} height={27} />
            <img src={logoDark} alt="" className={styles.logoDark} width={180} height={27} />
          </Link>
          <nav className={styles.nav} aria-label="Principal">
            {/* En tablet y celular no caben junto a la sesión: ahí van en el menú */}
            <span className={styles.siteLinks}>
              {SITE_LINKS.map((l) => (
                <NavLink key={l.to} to={l.to} className={styles.navLink}>
                  {l.label}
                </NavLink>
              ))}
            </span>
            <button
              type="button"
              className={styles.themeButton}
              onClick={toggleTheme}
              aria-label={`${LABEL[shown]}. Cambiar a ${LABEL[toggledTheme(theme)].toLowerCase()}`}
              title={LABEL[shown]}
            >
              <ThemeIcon theme={shown} />
            </button>
            {session.status === "authenticated" && (
              <>
                {isCustomer(session.me) && <QuotesLink />}
                {isCustomer(session.me) && <CartLink />}
                <NotificationBell realtime={realtime} />
                {canUsePanel(session.me) && (
                  <NavLink to="/panel" className={styles.navLink} title="Panel">
                    <span className={styles.hello}>Panel</span>
                    <span className={styles.helloShort}>
                      <svg width={20} height={20} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinejoin="round" aria-hidden="true">
                        <rect x="3" y="3" width="7" height="7" rx="1" />
                        <rect x="14" y="3" width="7" height="7" rx="1" />
                        <rect x="3" y="14" width="7" height="7" rx="1" />
                        <rect x="14" y="14" width="7" height="7" rx="1" />
                      </svg>
                      <span className="visually-hidden">Panel</span>
                    </span>
                  </NavLink>
                )}
                <NavLink to="/cuenta" className={styles.navLink} title="Mi cuenta">
                  <span className={styles.hello}>Hola, {session.me.firstName ?? session.me.email}</span>
                  <span className={styles.helloShort}>
                    <svg width={20} height={20} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" aria-hidden="true">
                      <circle cx="12" cy="8" r="4" />
                      <path d="M4 21a8 8 0 0 1 16 0" />
                    </svg>
                    <span className="visually-hidden">Mi cuenta</span>
                  </span>
                </NavLink>
                {/* En el celular no cabe: ahí se sale desde Mi cuenta */}
                <Button variant="secondary" onClick={signOut} className={styles.signOut}>
                  Salir
                </Button>
              </>
            )}
            {session.status === "anonymous" && (
              <>
                <NavLink to="/ingresar" className={`${styles.navLink} ${styles.wideOnly}`}>
                  Ingresar
                </NavLink>
                <Link to="/registro" className={styles.cta}>
                  Crear cuenta
                </Link>
              </>
            )}
            <button
              ref={menuButton}
              type="button"
              className={styles.menuButton}
              aria-expanded={menuOpen}
              aria-controls="menu-movil"
              aria-label={menuOpen ? "Cerrar menú" : "Abrir menú"}
              onClick={() => setMenuOpenAt(menuOpen ? null : pathname)}
            >
              <span className={styles.menuBar} />
              <span className={styles.menuBar} />
              <span className={styles.menuBar} />
            </button>
          </nav>
        </div>
        {menuOpen && (
          <nav id="menu-movil" aria-label="Menú" className={styles.mobileMenu}>
            {SITE_LINKS.map((l) => (
              <NavLink key={l.to} to={l.to} className={styles.mobileLink} onClick={closeMenu}>
                {l.label}
              </NavLink>
            ))}
            {session.status === "anonymous" && (
              <NavLink to="/ingresar" className={styles.mobileLink} onClick={closeMenu}>
                Ingresar
              </NavLink>
            )}
          </nav>
        )}
      </header>
      <main id="contenido" className={styles.main}>
        {session.status === "loading" ? <p className={styles.loading}>Cargando…</p> : <Outlet />}
      </main>
      <SiteFooter />
      <WhatsAppButton />
    </div>
    </CartProvider>
  );
}

function ThemeIcon({ theme }: { theme: Theme }) {
  const common = { width: 20, height: 20, viewBox: "0 0 24 24", fill: "none", stroke: "currentColor", strokeWidth: 2, strokeLinecap: "round" as const, "aria-hidden": true };
  if (theme === "light") {
    return (
      <svg {...common}>
        <circle cx="12" cy="12" r="4" />
        <path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4" />
      </svg>
    );
  }
  return (
    <svg {...common}>
      <path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z" />
    </svg>
  );
}
