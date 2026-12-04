import { useState } from "react";

import { usePageMeta } from "../layout/usePageMeta";
import { aboutSummary, businessModel, company, companyInfo, coverage, milestones, values } from "./content";
import styles from "./Site.module.css";
import { Icon, PageBand, Section } from "./SiteParts";

/** Nosotros: quiénes somos, cómo operamos, dónde estamos, la historia y los valores (propuesta de la fase 1). */
export function AboutPage() {
  const [open, setOpen] = useState<string | null>(milestones[0]?.year ?? null);
  usePageMeta({ title: "Nosotros", description: aboutSummary });

  return (
    <>
      <PageBand
        id="nosotros"
        eyebrow={company.legalName}
        title="Más de 50 años construyendo confianza"
        lead="Desde 1972 llevamos productos de consumo masivo a los comercios del sur de Colombia. Una historia de familia, trabajo y compromiso regional."
      />

      <Section id="quienes-somos" eyebrow="Información corporativa" title="Quiénes somos">
        <dl className={`${styles.grid} ${styles.plainList}`}>
          {companyInfo.map((item) => (
            <div key={item.label} className={styles.card}>
              <dt className={styles.cardLabel}>{item.label}</dt>
              <dd className={styles.infoValue}>{item.value}</dd>
            </div>
          ))}
        </dl>
      </Section>

      <Section id="modelo" eyebrow="Cómo operamos" title="Nuestro modelo">
        <ol className={styles.model}>
          {businessModel.map((step) => (
            <li key={step.label} className={`${styles.card} ${styles.modelStep} ${step.highlight ? styles.modelStepHighlight : ""}`}>
              <span className={styles.lineIcon}>
                <Icon name={step.icon} />
              </span>
              <span className={styles.modelLabel}>{step.label}</span>
              <span className={styles.cardText}>{step.detail}</span>
            </li>
          ))}
        </ol>
      </Section>

      <Section id="cobertura" eyebrow="Alcance geográfico" title="Cobertura regional">
        <ul className={`${styles.grid} ${styles.plainList}`}>
          {coverage.map((zone) => (
            <li key={zone.name} className={styles.card}>
              <span className={styles.lineIcon}>
                <Icon name="pin" />
              </span>
              <h3 className={styles.cardTitle}>{zone.name}</h3>
              <p className={styles.cardText}>{zone.detail}</p>
            </li>
          ))}
        </ul>
      </Section>

      <Section id="historia" eyebrow="Historia" title="Nuestra línea de tiempo" lead="Toca cada hito para conocer más detalles.">
        <ol className={styles.timeline}>
          {milestones.map((m) => {
            const isOpen = open === m.year;
            const detailId = `hito-${m.year}`;
            return (
              <li key={m.year} className={`${styles.milestone} ${isOpen ? styles.milestoneOpen : ""}`}>
                <button type="button" className={styles.milestoneButton} aria-expanded={isOpen} aria-controls={detailId} onClick={() => setOpen(isOpen ? null : m.year)}>
                  <span className={styles.milestoneYear}>{m.year}</span>
                  <span className={styles.milestoneTitle}>{m.title}</span>
                  <span className={styles.milestoneSign} aria-hidden="true">
                    {isOpen ? "−" : "+"}
                  </span>
                  <span className={styles.milestoneSummary}>{m.summary}</span>
                </button>
                <p id={detailId} className={styles.milestoneDetail} hidden={!isOpen}>
                  {m.detail}
                </p>
              </li>
            );
          })}
        </ol>
      </Section>

      <Section
        id="valores"
        eyebrow="Cultura"
        title="Lo que nos define"
        lead="Más de 50 años construyendo relaciones comerciales con valores que no han cambiado desde nuestra fundación en 1972."
      >
        <ul className={`${styles.grid} ${styles.plainList}`}>
          {values.map((v) => (
            <li key={v.name} className={`${styles.card} ${styles.valueItem}`}>
              <span className={styles.lineIcon}>
                <Icon name="check" />
              </span>
              <div>
                <h3 className={styles.cardTitle}>{v.name}</h3>
                <p className={styles.cardText}>{v.text}</p>
              </div>
            </li>
          ))}
        </ul>
      </Section>
    </>
  );
}
