import { Link } from "react-router";

import { PartnerCard } from "../catalog/CatalogPage";
import catalogStyles from "../catalog/Catalog.module.css";
import { GridSkeleton } from "../catalog/CatalogParts";
import { lineSlug } from "../catalog/lines";
import { useLines, useLineShowcase, usePartners, type LineShowcase } from "../catalog/queries";
import { aboutSummary, productLines, stats } from "./content";
import styles from "./Site.module.css";
import { Icon, Section, type IconName } from "./SiteParts";

const lineIcons: IconName[] = ["candy", "basket", "sparkle"];

/** Lo que sigue al hero en el inicio, como en la propuesta: cifras, líneas, aliados y quiénes somos. */
export function HomeSections() {
  const showcase = useLineShowcase();
  return (
    <>
      <section className={styles.stats} aria-label="Distrialdana en cifras">
        <ul className={styles.statsList}>
          {stats.map((s) => (
            <li key={s.label} className={styles.stat}>
              <span className={styles.statValue}>{s.value}</span>
              <span className={styles.statLabel}>{s.label}</span>
            </li>
          ))}
        </ul>
      </section>

      <Section id="lineas" eyebrow="Nuestros productos" title="Nuestras líneas" lead="Escoge una línea para ver nuestros aliados y sus referencias.">
        <ul className={`${styles.grid} ${styles.plainList}`}>
          {productLines.map((line, i) => {
            const items = showcase.data?.find((s) => lineSlug(s) === line.slug)?.items ?? [];
            return (
            <li key={line.slug}>
              <Link to={`/catalogo/${line.slug}`} className={`${styles.card} ${styles.cardLink}`}>
                {items.length > 0 ? (
                  <LineStrip items={items} />
                ) : (
                  <span className={styles.lineIcon}>
                    <Icon name={lineIcons[i % lineIcons.length]} />
                  </span>
                )}
                <span className={styles.cardLabel}>Línea</span>
                <h3 className={styles.cardTitle}>{line.name}</h3>
                <p className={styles.cardText}>{line.description}</p>
                <span className={styles.cardMore} aria-hidden="true">
                  Explorar →
                </span>
              </Link>
            </li>
            );
          })}
        </ul>
      </Section>

      <PartnersSection />

      <Section id="quienes-somos" eyebrow="¿Quiénes somos?" title="Una distribuidora con más de cinco décadas de respaldo">
        <div className={`${styles.card} ${styles.summary}`}>
          <p>{aboutSummary}</p>
          <Link to="/nosotros" className={styles.button}>
            Conoce más de nosotros
          </Link>
        </div>
      </Section>
    </>
  );
}

/**
 * La tira de imágenes de una línea (E4 de 12-ux-ui/catalog-redesign.md): avanza despacio sola y se detiene con el
 * mouse o el foco en la tarjeta. Va dos veces para que el giro no salte; con "reducir movimiento" va una sola, quieta y
 * con desplazamiento de lado. Es decorativa: la tarjeta ya dice a dónde lleva.
 */
function LineStrip({ items }: { items: LineShowcase["items"] }) {
  return (
    <span className={styles.lineStrip} aria-hidden="true">
      <span className={styles.lineStripTrack}>
        {[0, 1].map((copy) =>
          items.map((item) => (
            <img key={`${copy}-${item.slug}`} src={item.imageUrl} alt="" loading="lazy" className={copy ? styles.lineStripCopy : undefined} />
          )),
        )}
      </span>
    </span>
  );
}

/** Los aliados salen del catálogo (05-catalog), así que cuadran solos con lo que se administra en el panel. */
function PartnersSection() {
  const lines = useLines();
  const partners = usePartners();
  // Si el catálogo no responde, el inicio sigue sirviendo sin esta sección
  if (partners.isError || (partners.data && partners.data.length === 0)) return null;

  return (
    <Section id="aliados" eyebrow="Nuestros aliados" title="Aliados estratégicos" lead="Trabajamos con marcas líderes para garantizar calidad y disponibilidad en cada pedido.">
      {partners.isPending ? (
        <GridSkeleton count={6} />
      ) : (
        <ul aria-label="Aliados" className={catalogStyles.partners}>
          {partners.data.map((partner) => (
            <li key={partner.partnerId}>
              <PartnerCard partner={partner} lineName={lines.data?.find((l) => l.lineId === partner.lineId)?.name} />
            </li>
          ))}
        </ul>
      )}
    </Section>
  );
}
