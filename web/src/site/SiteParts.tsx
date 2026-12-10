import type { ReactNode } from "react";

import styles from "./Site.module.css";

/** La franja verde con la que abren Nosotros y Contacto. */
export function PageBand({ eyebrow, title, lead, id, chips }: { eyebrow: string; title: string; lead?: string; id: string; chips?: string[] }) {
  return (
    <header className={styles.band}>
      <p className={styles.eyebrow}>{eyebrow}</p>
      <h1 id={id} className={styles.bandTitle}>
        {title}
      </h1>
      {lead && <p className={styles.bandLead}>{lead}</p>}
      {chips && (
        <ul className={styles.bandChips}>
          {chips.map((chip) => (
            <li key={chip}>{chip}</li>
          ))}
        </ul>
      )}
    </header>
  );
}

/** Una sección con su etiqueta, su título y, si hace falta, una línea de contexto. */
export function Section({ id, eyebrow, title, lead, children }: { id: string; eyebrow: string; title: string; lead?: string; children: ReactNode }) {
  return (
    <section className={styles.section} aria-labelledby={id}>
      <div className={styles.sectionHeader}>
        <p className={styles.eyebrow}>{eyebrow}</p>
        <h2 id={id} className={styles.sectionTitle}>
          {title}
        </h2>
        {lead && <p className={styles.sectionLead}>{lead}</p>}
      </div>
      {children}
    </section>
  );
}

export type IconName = "factory" | "truck" | "store" | "person" | "candy" | "basket" | "sparkle" | "pin" | "phone" | "clock" | "check" | "map" | "shield";

// Trazos al estilo de Lucide (el set del sistema de diseño), dibujados aquí para no sumar una dependencia por pocos íconos
const paths: Record<IconName, ReactNode> = {
  factory: <path d="M2 20h20M4 20V9l5 3V9l5 3V9l5 3v8M17 5h2v4" />,
  truck: (
    <>
      <path d="M3 6h11v10H3zM14 10h4l3 3v3h-7" />
      <circle cx="7" cy="17" r="2" />
      <circle cx="17" cy="17" r="2" />
    </>
  ),
  store: <path d="M4 10v10h16V10M3 6l2-3h14l2 3v2a3 3 0 0 1-6 0 3 3 0 0 1-6 0 3 3 0 0 1-6 0zM10 20v-5h4v5" />,
  person: (
    <>
      <circle cx="12" cy="8" r="4" />
      <path d="M4 21a8 8 0 0 1 16 0" />
    </>
  ),
  candy: (
    <>
      <circle cx="12" cy="12" r="4" />
      <path d="M8.5 9.5 4 6l-1 4 2.5 1.5M15.5 14.5 20 18l1-4-2.5-1.5" />
    </>
  ),
  basket: <path d="M5 10h14l-1.5 9h-11zM9 10l3-6 3 6M9 14v2M12 14v2M15 14v2" />,
  sparkle: <path d="M12 3v4M12 17v4M3 12h4M17 12h4M6 6l2.5 2.5M15.5 15.5 18 18M6 18l2.5-2.5M15.5 8.5 18 6" />,
  pin: (
    <>
      <path d="M12 21s-7-6.2-7-11a7 7 0 0 1 14 0c0 4.8-7 11-7 11z" />
      <circle cx="12" cy="10" r="2.5" />
    </>
  ),
  phone: <path d="M5 3h4l2 5-2.5 1.5a11 11 0 0 0 6 6L16 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 5a2 2 0 0 1 2-2z" />,
  clock: (
    <>
      <circle cx="12" cy="12" r="9" />
      <path d="M12 7v5l3 2" />
    </>
  ),
  check: <path d="M5 12l5 5L20 7" />,
  map: <path d="M9 4 3 6v14l6-2 6 2 6-2V4l-6 2zM9 4v14M15 6v14" />,
  shield: (
    <>
      <path d="M12 3 4 6v6c0 5 3.5 8 8 9 4.5-1 8-4 8-9V6z" />
      <path d="m9 12 2 2 4-4" />
    </>
  ),
};

export function Icon({ name, size = 24 }: { name: IconName; size?: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={2}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      {paths[name]}
    </svg>
  );
}
