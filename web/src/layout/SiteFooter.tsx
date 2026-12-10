import { Link } from "react-router";

import logoDark from "../assets/logo-oscuro.webp";
import logo from "../assets/logo.webp";
import { usePartners } from "../catalog/queries";
import { agencies, company, productLines } from "../site/content";
import { publicPolicies } from "../site/policies";
import styles from "./Layout.module.css";

const SITE_LINKS = [
  { to: "/catalogo", label: "Catálogo" },
  { to: "/nosotros", label: "Nosotros" },
  { to: "/contacto", label: "Contacto" },
];

/**
 * El pie, como en la propuesta: la empresa, aliados, catálogo, legal y sedes. Los aliados salen del catálogo
 * (05-catalog); si no responde, esa columna no aparece. Sin los enlaces internos del prototipo (prototype-to-platform.md).
 */
export function SiteFooter() {
  const partners = usePartners();

  return (
    <footer className={styles.footer}>
      <div className={styles.footerGrid}>
        <div className={styles.footerBrand}>
          <img src={logo} alt="" className={`${styles.footerLogo} ${styles.logoLight}`} width={180} height={27} />
          <img src={logoDark} alt="" className={`${styles.footerLogo} ${styles.logoDark}`} width={180} height={27} />
          <p>
            {company.legalName}. Fundada en {company.founded} en {company.hometown}. Distribución mayorista de consumo masivo en
            Huila, Caquetá, Tolima y Putumayo.
          </p>
          <nav aria-label="La empresa" className={styles.footerNav}>
            {SITE_LINKS.map((l) => (
              <Link key={l.to} to={l.to}>
                {l.label}
              </Link>
            ))}
          </nav>
        </div>

        {partners.data && partners.data.length > 0 && (
          <FooterColumn title="Aliados">
            {partners.data.map((p) => (
              <li key={p.partnerId}>
                <Link to={`/aliados/${p.partnerId}`}>{p.name}</Link>
              </li>
            ))}
          </FooterColumn>
        )}

        <FooterColumn title="Catálogo">
          {productLines.map((line) => (
            <li key={line.slug}>
              <Link to={`/catalogo/${line.slug}`}>{line.name}</Link>
            </li>
          ))}
        </FooterColumn>

        <FooterColumn title="Legal">
          {publicPolicies.map((p) => (
            <li key={p.slug}>
              <Link to={`/politicas/${p.slug}`}>{p.short}</Link>
            </li>
          ))}
          <li>
            <Link to="/aviso-legal">Aviso legal</Link>
          </li>
        </FooterColumn>

        <FooterColumn title="Sedes">
          {agencies.map((a) => (
            <li key={a.id}>
              <Link to="/contacto">
                {a.name}, {a.zone}
              </Link>
            </li>
          ))}
        </FooterColumn>
      </div>
      <p className={styles.footerBottom}>
        © {new Date().getFullYear()} {company.tradeName}. Todos los derechos reservados.
      </p>
    </footer>
  );
}

function FooterColumn({ title, children }: { title: string; children: React.ReactNode }) {
  const id = `pie-${title.toLowerCase()}`;
  return (
    <nav aria-labelledby={id} className={styles.footerCol}>
      <h2 id={id}>{title}</h2>
      <ul>{children}</ul>
    </nav>
  );
}
