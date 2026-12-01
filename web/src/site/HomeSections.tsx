import { Link } from "react-router";

import { aboutSummary, productLines, stats } from "./content";
import styles from "./Site.module.css";
import { Icon, Section, type IconName } from "./SiteParts";

const lineIcons: IconName[] = ["candy", "basket", "sparkle"];

/** Lo que sigue al hero en el inicio: las cifras, las líneas de producto y el resumen de Nosotros. */
export function HomeSections() {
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

      <Section id="lineas" eyebrow="Nuestros productos" title="Nuestras líneas" lead="Muy pronto vas a poder ver el catálogo de cada línea, con sus aliados y sus referencias.">
        <ul className={`${styles.grid} ${styles.plainList}`}>
          {productLines.map((line, i) => (
            <li key={line.name} className={styles.card}>
              <span className={styles.lineIcon}>
                <Icon name={lineIcons[i % lineIcons.length]} />
              </span>
              <span className={styles.cardLabel}>Línea</span>
              <h3 className={styles.cardTitle}>{line.name}</h3>
              <p className={styles.cardText}>{line.description}</p>
            </li>
          ))}
        </ul>
      </Section>

      <Section id="quienes-somos" eyebrow="¿Quiénes somos?" title="Una distribuidora cerca de tu negocio">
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
