import { Link } from "react-router";

import { usePageMeta } from "../layout/usePageMeta";
import { agencies, company, serviceChannels } from "./content";
import styles from "./Site.module.css";
import { PageBand } from "./SiteParts";

/**
 * /aviso-legal: quién es el titular del sitio, cómo contactarlo y qué guarda el navegador (12-ux-ui/public-site.md).
 * Solo datos de la propuesta aprobada; el NIT aparece cuando se confirme (Q-066).
 */
export function LegalNoticePage() {
  usePageMeta({
    title: "Aviso legal",
    description: `Titular del sitio de ${company.tradeName}, datos de contacto y cookies que usa.`,
  });
  const main = agencies.find((a) => a.main) ?? agencies[0];

  const holder = [
    { label: "Razón social", value: company.legalName },
    { label: "Nombre comercial", value: company.tradeName },
    ...(company.nit ? [{ label: "NIT", value: company.nit }] : []),
    ...(main ? [{ label: "Domicilio", value: main.address }] : []),
    { label: "Correo", value: serviceChannels.email },
    { label: "Teléfonos", value: `${serviceChannels.phone} · ${serviceChannels.mobile}` },
  ];

  return (
    <>
      <PageBand id="aviso-legal" eyebrow="Información corporativa" title="Aviso legal" />

      <article className={`${styles.section} ${styles.policy}`} aria-labelledby="aviso-legal">
        <section className={styles.policySection}>
          <h2>Titular del sitio</h2>
          <dl className={styles.policyFacts}>
            {holder.map((f) => (
              <div key={f.label} className={styles.policyFact}>
                <dt>{f.label}</dt>
                <dd>{f.value}</dd>
              </div>
            ))}
          </dl>
        </section>

        <section className={styles.policySection}>
          <h2>Datos personales</h2>
          <p>
            Cómo se tratan los datos de quien crea una cuenta está en la{" "}
            <Link to="/politicas/datos-personales">política de tratamiento de datos personales</Link>. Las demás políticas de
            la empresa están en <Link to="/politicas">Políticas</Link>.
          </p>
        </section>

        <section className={styles.policySection}>
          <h2>Cookies</h2>
          <p>
            El sitio no usa cookies de publicidad ni de analítica. Esto es lo único que guarda el navegador:
          </p>
          <table className={styles.legalTable}>
            <caption>Cookies y almacenamiento del navegador</caption>
            <thead>
              <tr>
                <th scope="col">Qué</th>
                <th scope="col">Para qué</th>
                <th scope="col">Cuándo</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td>Cookie de renovación de la sesión</td>
                <td>Mantener abierta la sesión de quien ingresa. No se puede leer desde la página</td>
                <td>Solo al ingresar; se borra al cerrar la sesión</td>
              </tr>
              <tr>
                <td>Preferencia de tema</td>
                <td>Recordar el modo claro u oscuro</td>
                <td>Solo si se cambia el tema</td>
              </tr>
              <tr>
                <td>Mapas de Google</td>
                <td>Mostrar la ubicación de cada sede. Google puede guardar sus propias cookies</td>
                <td>Solo si se pulsa "Ver mapa" en Contacto</td>
              </tr>
            </tbody>
          </table>
        </section>
      </article>
    </>
  );
}
