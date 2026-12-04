import { useQuery } from "@tanstack/react-query";
import { useRef, useState, type KeyboardEvent } from "react";
import { Link } from "react-router";

import { api, problemOf } from "../api/api";
import { usePageMeta } from "../layout/usePageMeta";
import { agencies, company } from "./content";
import styles from "./Site.module.css";
import { Icon, PageBand } from "./SiteParts";
import { AgenciesData } from "./StructuredData";

/** "Puerto Asís" y "puerto asis" son el mismo municipio. */
const sameName = (a: string, b: string) => a.localeCompare(b, "es", { sensitivity: "base" }) === 0;

/**
 * Los municipios que atiende la agencia, de la misma cobertura del panel (04-locations, GET /coverage, sin sesión).
 * La agencia de la página se reconoce por el municipio donde queda. Si no hay datos, no se muestra nada.
 */
function CoverageList({ agencyName }: { agencyName: string }) {
  const coverage = useQuery({
    queryKey: ["locations", "coverage"],
    queryFn: async () => {
      const { data, error } = await api.locations.GET("/coverage");
      if (!data) throw problemOf(error);
      return data.items;
    },
    staleTime: 5 * 60_000,
  });
  const municipalities = coverage.data?.find((a) => sameName(a.municipalityName, agencyName))?.municipalities ?? [];
  if (municipalities.length === 0) return null;

  return (
    <details className={styles.coverage}>
      <summary>Municipios de cobertura ({municipalities.length})</summary>
      <ul>
        {municipalities.map((m) => (
          <li key={m.municipalityId}>{m.name}</li>
        ))}
      </ul>
    </details>
  );
}

/** Contacto: las agencias en pestañas, cada una con su ubicación, teléfonos, horario, mapa y cobertura. */
export function ContactPage() {
  const [selected, setSelected] = useState(0);
  // Los mapas de Google ponen cookies de terceros: cargan solo si la persona los pide (TD-027)
  const [showMaps, setShowMaps] = useState(false);
  const tabRefs = useRef<(HTMLButtonElement | null)[]>([]);
  const agency = agencies[selected];
  usePageMeta({
    title: "Contacto",
    description: `Sedes y agencias de ${company.tradeName} en ${agencies.map((a) => `${a.name} (${a.zone})`).join(", ")}: direcciones, teléfonos y horarios.`,
  });

  // Las flechas, Inicio y Fin mueven entre pestañas, como pide el patrón de pestañas de WAI-ARIA
  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    const last = agencies.length - 1;
    const next =
      event.key === "ArrowRight" ? (selected === last ? 0 : selected + 1)
      : event.key === "ArrowLeft" ? (selected === 0 ? last : selected - 1)
      : event.key === "Home" ? 0
      : event.key === "End" ? last
      : null;
    if (next === null) return;
    event.preventDefault();
    setSelected(next);
    tabRefs.current[next]?.focus();
  };

  return (
    <>
      <AgenciesData />
      <PageBand
        id="contacto"
        eyebrow="Estamos para atenderte"
        title="Nuestras agencias"
        lead="Cuatro puntos de operación para cubrir Huila, Caquetá, Tolima y Putumayo. Escoge una agencia para ver su ubicación y sus datos."
      />

      <div role="tablist" aria-label="Agencias" className={styles.tabs} onKeyDown={onKeyDown}>
        {agencies.map((a, i) => (
          <button
            key={a.id}
            ref={(el) => {
              tabRefs.current[i] = el;
            }}
            type="button"
            role="tab"
            id={`tab-${a.id}`}
            aria-selected={i === selected}
            aria-controls="agencia"
            tabIndex={i === selected ? 0 : -1}
            className={styles.tab}
            onClick={() => setSelected(i)}
          >
            <span className={styles.tabZone}>{a.zone}</span>
            <span className={styles.tabName}>{a.name}</span>
          </button>
        ))}
      </div>

      <div role="tabpanel" id="agencia" aria-labelledby={`tab-${agency.id}`} className={`${styles.agency} ${styles.section}`}>
        {showMaps ? (
          <iframe
            key={agency.id}
            className={styles.map}
            src={agency.mapUrl}
            title={`Mapa de la sede de ${agency.name}`}
            loading="lazy"
            referrerPolicy="no-referrer-when-downgrade"
            allowFullScreen
          />
        ) : (
          <div className={`${styles.map} ${styles.mapOff}`}>
            <Icon name="map" size={28} />
            <p>El mapa lo muestra Google, que puede guardar sus propias cookies.</p>
            <button type="button" className={styles.mapButton} onClick={() => setShowMaps(true)}>
              Ver mapa
            </button>
            <a
              href={`https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(agency.address)}`}
              target="_blank"
              rel="noreferrer"
            >
              Abrir en Google Maps
            </a>
          </div>
        )}
        <div className={styles.card}>
          <span className={styles.badge}>{agency.main ? "Sede principal" : "Agencia"}</span>
          <h2 className={styles.agencyTitle}>{agency.name}</h2>
          <ul className={styles.facts}>
            <li className={styles.fact}>
              <Icon name="pin" size={20} />
              <p>{agency.address}</p>
            </li>
            <li className={styles.fact}>
              <Icon name="store" size={20} />
              <p>{company.legalName}</p>
            </li>
            <li className={styles.fact}>
              <Icon name="phone" size={20} />
              <p>{agency.phones.join(" · ")}</p>
            </li>
            <li className={styles.fact}>
              <Icon name="clock" size={20} />
              <div>
                {agency.hours.map((h) => (
                  <p key={h}>{h}</p>
                ))}
              </div>
            </li>
          </ul>
          <CoverageList agencyName={agency.name} />
        </div>
      </div>

      <section className={`${styles.cta} ${styles.section}`} aria-labelledby="contacto-cuenta">
        <div>
          <h2 id="contacto-cuenta">¿Quieres hacer un pedido?</h2>
          <p>Crea tu cuenta y muy pronto vas a poder cotizar desde aquí.</p>
        </div>
        <Link to="/registro" className={styles.ctaButton}>
          Crear cuenta
        </Link>
      </section>
    </>
  );
}
