import { useLocation } from "react-router";

import styles from "./Layout.module.css";

const GREETING = "Hola, vengo de la página de Distrialdana.";

/** El enlace de wa.me con el saludo; null si no hay número (12-ux-ui/public-site.md, Q-067). */
export function whatsAppLink(number: string | undefined): string | null {
  const digits = (number ?? "").replace(/\D/g, "");
  return digits ? `https://wa.me/${digits}?text=${encodeURIComponent(GREETING)}` : null;
}

/** Solo en la zona pública: en el panel y en la cuenta estorba. */
export const showsWhatsApp = (pathname: string) => !/^\/(panel|cuenta)(\/|$)/.test(pathname);

/** El botón fijo de WhatsApp. Sin VITE_WHATSAPP_NUMBER no aparece. */
export function WhatsAppButton() {
  const { pathname } = useLocation();
  const href = whatsAppLink(import.meta.env.VITE_WHATSAPP_NUMBER);
  if (!href || !showsWhatsApp(pathname)) return null;

  return (
    <a className={styles.whatsApp} href={href} target="_blank" rel="noreferrer" aria-label="Escríbenos por WhatsApp">
      <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <path d="M21 11.5a8.4 8.4 0 0 1-12.3 7.4L3 21l2-5.5A8.4 8.4 0 1 1 21 11.5z" />
      </svg>
      <span>WhatsApp</span>
    </a>
  );
}
