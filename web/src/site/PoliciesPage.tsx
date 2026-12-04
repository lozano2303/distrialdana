import { Link, useParams } from "react-router";

import { usePageMeta } from "../layout/usePageMeta";
import { NotFoundPage } from "../pages/HomePage";
import { company, serviceChannels } from "./content";
import { policies, policiesIntro, policyBySlug } from "./policies";
import styles from "./Site.module.css";
import { Icon, PageBand, Section } from "./SiteParts";

/** /politicas: las políticas corporativas y a quién escribir por ellas (propuesta de la fase 1). */
export function PoliciesPage() {
  usePageMeta({ title: "Políticas", description: policiesIntro });
  return (
    <>
      <PageBand id="politicas" eyebrow="Información corporativa" title="Políticas y normativas" lead={policiesIntro} />

      <Section id="politicas-vigentes" eyebrow="Compromiso institucional" title="Políticas corporativas">
        <ul className={`${styles.grid} ${styles.plainList}`}>
          {policies.map((p) => (
            <li key={p.slug}>
              <Link to={`/politicas/${p.slug}`} className={`${styles.card} ${styles.cardLink}`}>
                <span className={styles.cardLabel}>Vigencia: {p.effective}</span>
                <h3 className={styles.cardTitle}>{p.title}</h3>
                <p className={styles.cardText}>{p.summary}</p>
                <span className={styles.cardMore} aria-hidden="true">
                  Leer política →
                </span>
              </Link>
            </li>
          ))}
        </ul>
      </Section>

      <Section id="politicas-contacto" eyebrow="Consultas y reclamos" title="Información de contacto" lead="Para consultas, peticiones o reclamos sobre nuestras políticas puedes escribirnos o llamarnos.">
        <ContactCard />
      </Section>
    </>
  );
}

/** /politicas/{slug}: el texto completo de una política. */
export function PolicyPage() {
  const policy = policyBySlug(useParams().slug);
  usePageMeta({ title: policy?.title, description: policy?.summary, skip: !policy });
  if (!policy) return <NotFoundPage />;

  return (
    <>
      <PageBand id="politica" eyebrow="Política corporativa" title={policy.title} />

      <article className={`${styles.section} ${styles.policy}`} aria-labelledby="politica">
        <Link to="/politicas" className={styles.backLink}>
          ← Volver a políticas
        </Link>

        <dl className={styles.policyFacts}>
          {policy.facts.map((f) => (
            <div key={f.label} className={styles.policyFact}>
              <dt>{f.label}</dt>
              <dd>{f.value}</dd>
            </div>
          ))}
        </dl>

        {policy.intro.map((p) => (
          <p key={p} className={styles.policyIntro}>
            {p}
          </p>
        ))}

        {policy.sections.map((s) => {
          const Heading = s.level === 3 ? "h3" : "h2";
          return (
            <section key={s.heading} className={styles.policySection}>
              <Heading>{s.heading}</Heading>
              {s.items && (
                <ul>
                  {s.items.map((item) => (
                    <li key={item}>{item}</li>
                  ))}
                </ul>
              )}
              {s.paragraphs?.map((p) => <p key={p}>{p}</p>)}
            </section>
          );
        })}
      </article>
    </>
  );
}

function ContactCard() {
  return (
    <div className={styles.card}>
      <ul className={styles.facts}>
        <li className={styles.fact}>
          <Icon name="store" size={20} />
          <p>{company.legalName}</p>
        </li>
        <li className={styles.fact}>
          <Icon name="phone" size={20} />
          <p>
            {serviceChannels.phone} · {serviceChannels.mobile}
          </p>
        </li>
        <li className={styles.fact}>
          <Icon name="check" size={20} />
          <p>
            <a href={`mailto:${serviceChannels.email}`}>{serviceChannels.email}</a>
          </p>
        </li>
        <li className={styles.fact}>
          <Icon name="pin" size={20} />
          <p>Parque Industrial Palermo, Bodega E-2, Vereda Oriente, Palermo, Huila</p>
        </li>
      </ul>
    </div>
  );
}
