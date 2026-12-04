import { Link, NavLink, useParams } from "react-router";

import { problemOf } from "../api/api";
import { ProblemAlert } from "../components/ui";
import { usePageMeta } from "../layout/usePageMeta";
import { NotFoundPage } from "../pages/HomePage";
import styles from "./Catalog.module.css";
import { GridSkeleton, PlaceholderImage, SearchBox } from "./CatalogParts";
import { lineBySlug, lineSlug } from "./lines";
import { useLines, usePartners, type Partner } from "./queries";

/** HU-CAT-001: las líneas como filtro y los aliados de cada una (/catalogo y /catalogo/{línea}). */
export function CatalogPage() {
  const { line: slug } = useParams();
  const lines = useLines();
  const line = slug && lines.data ? lineBySlug(lines.data, slug) : undefined;
  const partners = usePartners(line?.lineId);
  const missing = Boolean(slug && lines.data && !line);
  usePageMeta({
    title: line ? `${line.name} | Catálogo` : "Catálogo",
    description: "El catálogo de Distrialdana por línea y aliado: confitería, comida y aseo para tiendas y supermercados.",
    skip: missing,
  });

  if (missing) return <NotFoundPage />;
  const error = lines.error ?? partners.error;

  return (
    <>
      <header className={styles.pageHeader}>
        <h1>Catálogo</h1>
        <p className={styles.lead}>Productos de nuestros aliados. Las cajas disponibles se ven al ingresar.</p>
        <SearchBox />
      </header>

      {lines.data && (
        <nav aria-label="Líneas" className={styles.chips}>
          <NavLink to="/catalogo" end className={styles.chip}>
            Todos
          </NavLink>
          {lines.data.map((l) => (
            <NavLink key={l.lineId} to={`/catalogo/${lineSlug(l)}`} className={styles.chip}>
              {l.name}
            </NavLink>
          ))}
        </nav>
      )}

      {error && <ProblemAlert problem={problemOf(error)} />}
      {(lines.isPending || partners.isPending) && !error && <GridSkeleton count={6} />}
      {partners.data && partners.data.length === 0 && <p className={styles.empty}>Todavía no hay aliados en esta línea.</p>}
      {partners.data && partners.data.length > 0 && (
        <ul aria-label="Aliados" className={styles.partners}>
          {partners.data.map((partner) => (
            <li key={partner.partnerId}>
              <PartnerCard partner={partner} lineName={lines.data?.find((l) => l.lineId === partner.lineId)?.name} />
            </li>
          ))}
        </ul>
      )}
    </>
  );
}

/** La tarjeta de un aliado: logo, nombre, línea y marcas. También la usa el inicio. */
export function PartnerCard({ partner, lineName }: { partner: Partner; lineName?: string }) {
  const brands = partner.brands.map((b) => b.name).join(" · ");
  return (
    <Link to={`/aliados/${partner.partnerId}`} className={styles.partner}>
      <span className={styles.partnerLogo}>{partner.logoUrl ? <img src={partner.logoUrl} alt="" loading="lazy" /> : <PlaceholderImage />}</span>
      <span className={styles.partnerBody}>
        <span className={styles.partnerName}>{partner.name}</span>
        {lineName && <span className={styles.partnerLine}>{lineName}</span>}
        {brands && <span className={styles.partnerBrands}>{brands}</span>}
      </span>
    </Link>
  );
}
