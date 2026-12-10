import { Link, useParams } from "react-router";

import { useSession } from "../session/SessionProvider";

import { usePageMeta } from "../layout/usePageMeta";
import { NotFoundPage } from "../pages/HomePage";
import { company, serviceChannels } from "./content";
import { policyImages } from "./policyImages";
import { policiesIntro, policyBySlug, publicPolicies, staffPolicies, type Policy } from "./policies";
import styles from "./Site.module.css";
import { Icon, PageBand, Section } from "./SiteParts";

/** El personal: una cuenta interna con sesión. Es quien ve las políticas internas (D3 de las pruebas E2E). */
export function useIsStaff(): boolean {
  const { session } = useSession();
  return session.status === "authenticated" && session.me.userType === "internal";
}

/** Una política con su imagen, como en la propuesta. Las del personal no tienen imagen: llevan un ícono. */
export function PolicyItem({ policy }: { policy: Policy }) {
  const image = policyImages[policy.slug];
  return (
    <Link to={`/politicas/${policy.slug}`} className={`${styles.card} ${styles.cardLink} ${styles.policyItem}`}>
      {image ? (
        <img src={image} alt="" className={styles.policyImage} width={96} height={96} loading="lazy" />
      ) : (
        <span className={`${styles.policyImage} ${styles.policyImageIcon}`}>
          <Icon name="shield" size={36} />
        </span>
      )}
      <span>
        <span className={styles.cardTitle}>{policy.title}</span>
        <span className={styles.cardText}>{policy.summary}</span>
      </span>
    </Link>
  );
}

/** /politicas: las políticas corporativas y a quién escribir por ellas (propuesta de la fase 1). */
export function PoliciesPage() {
  const staff = useIsStaff();
  usePageMeta({ title: "Políticas", description: policiesIntro });
  return (
    <>
      <PageBand id="politicas" eyebrow="Información corporativa" title="Políticas y normativas" lead={policiesIntro} />

      <Section id="politicas-vigentes" eyebrow="Compromiso institucional" title="Políticas corporativas">
        <PolicyList policies={publicPolicies} />
      </Section>

      {staff && (
        <Section id="politicas-personal" eyebrow="Solo para el personal" title="Políticas internas" lead="Las ves porque ingresaste con una cuenta del personal.">
          <PolicyList policies={staffPolicies} />
        </Section>
      )}

      <Section id="politicas-contacto" eyebrow="Consultas y reclamos" title="Información de contacto" lead="Para consultas, peticiones o reclamos sobre nuestras políticas puedes escribirnos o llamarnos.">
        <ContactCard />
      </Section>
    </>
  );
}

/** /politicas/{slug}: el texto completo de una política. */
export function PolicyPage() {
  const found = policyBySlug(useParams().slug);
  const { session } = useSession();
  const staff = useIsStaff();
  // Las del personal no abren por enlace directo para los demás: para ellos no existen
  const policy = found?.audience === "staff" && !staff ? undefined : found;
  usePageMeta({ title: policy?.title, description: policy?.summary, skip: !policy });
  if (found?.audience === "staff" && session.status === "loading") return null;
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

function PolicyList({ policies }: { policies: Policy[] }) {
  return (
    <ul className={`${styles.policyList} ${styles.plainList}`}>
      {policies.map((p) => (
        <li key={p.slug}>
          <PolicyItem policy={p} />
        </li>
      ))}
    </ul>
  );
}

export function ContactCard() {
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
