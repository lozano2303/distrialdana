import { useState } from "react";

import { usePageMeta } from "../layout/usePageMeta";
import { aboutSummary, agencies, businessModel, company, companyInfo, coverage, milestones, serviceChannels, values } from "./content";
import { PolicyItem, useIsStaff } from "./PoliciesPage";
import { publicPolicies, staffPolicies } from "./policies";
import styles from "./Site.module.css";
import { Icon, PageBand, Section } from "./SiteParts";

/** Nosotros: quiénes somos, cómo operamos, dónde estamos, la historia y los valores (propuesta de la fase 1). */
export function AboutPage() {
  const [open, setOpen] = useState<string | null>(milestones[0]?.year ?? null);
  const staff = useIsStaff();
  usePageMeta({ title: "Nosotros", description: aboutSummary });

  return (
    <>
      <PageBand
        id="nosotros"
        eyebrow={company.legalName}
        title="Más de 50 años construyendo confianza"
        lead="Desde 1972 llevamos productos de consumo masivo a los comercios del sur de Colombia. Una historia de familia, trabajo y compromiso regional."
        chips={[`Fundada en ${company.founded}`, company.hometown, `${coverage.length} departamentos`, `${agencies.length} sedes`]}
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
              // D2 de las pruebas E2E: el año va dentro de la bolita y el detalle se despliega dentro del mismo recuadro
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

      {/* D3 de las pruebas E2E: las políticas junto a la cultura, como en la propuesta */}
      <Section id="politicas-cultura" eyebrow="Compromiso institucional" title="Políticas y cultura">
        <div className={styles.twoCol}>
          <div>
            <h3 className={styles.colTitle}>Políticas corporativas</h3>
            <ul className={`${styles.policyList} ${styles.plainList}`}>
              {[...publicPolicies, ...(staff ? staffPolicies : [])].map((p) => (
                <li key={p.slug}>
                  <PolicyItem policy={p} />
                </li>
              ))}
            </ul>
            <div className={`${styles.card} ${styles.policyContact}`}>
              <h4 className={styles.cardTitle}>Consultas y reclamos</h4>
              <p className={styles.cardText}>Para ejercer tus derechos o presentar peticiones sobre nuestras políticas:</p>
              <ul className={styles.plainList}>
                <li>
                  Correo: <a href={`mailto:${serviceChannels.email}`}>{serviceChannels.email}</a>
                </li>
                <li>Teléfono: {serviceChannels.phone}</li>
                <li>Celular: {serviceChannels.mobile}</li>
              </ul>
            </div>
          </div>

          <div>
            <h3 className={styles.colTitle}>Lo que nos define</h3>
            <p className={styles.cardText}>Más de 50 años construyendo relaciones comerciales con valores que no han cambiado desde nuestra fundación en 1972.</p>
            <ul className={`${styles.valueList} ${styles.plainList}`}>
              {values.map((v) => (
                <li key={v.name} className={styles.valueItem}>
                  <span className={styles.lineIcon}>
                    <Icon name="check" />
                  </span>
                  <div>
                    <h4 className={styles.cardTitle}>{v.name}</h4>
                    <p className={styles.cardText}>{v.text}</p>
                  </div>
                </li>
              ))}
            </ul>
          </div>
        </div>
      </Section>
    </>
  );
}
