import { Link, useParams, useSearchParams } from "react-router";

import { problemOf } from "../api/api";
import { ProblemAlert } from "../components/ui";
import { useCart } from "../cart/CartProvider";
import { usePageMeta } from "../layout/usePageMeta";
import { NotFoundPage } from "../pages/HomePage";
import styles from "./Catalog.module.css";
import { Breadcrumbs, PlaceholderImage, ProductGrid, SearchBox } from "./CatalogParts";
import { lineSlug } from "./lines";
import { useLines, usePartners, useProducts, type Line, type Partner } from "./queries";

/** Un número de la URL; lo que no es un entero positivo no filtra. */
function idParam(value: string | null) {
  const n = Number(value);
  return value && Number.isInteger(n) && n > 0 ? n : undefined;
}

/**
 * El catálogo de un aliado (/aliados/{id}, E2 de 12-ux-ui/catalog-redesign.md): la franja con su logo y su
 * descripción, los aliados de su línea a un lado y las líneas al otro, y las etiquetas de categoría y de marca. Los
 * filtros van en la URL (?categoria=&marca=, y ?segmento= dentro de una categoría) para poder compartir o volver. Las
 * categorías salen de /lines?partnerId: solo las que tienen productos de este aliado, con cuántos.
 */
export function PartnerPage() {
  const partnerId = Number(useParams().partnerId);
  const valid = Number.isInteger(partnerId) && partnerId > 0;
  const [params, setParams] = useSearchParams();
  const categoryId = idParam(params.get("categoria"));
  const segmentId = categoryId ? idParam(params.get("segmento")) : undefined;
  const brandId = idParam(params.get("marca"));

  const partners = usePartners();
  const allLines = useLines();
  const lines = useLines(valid ? partnerId : undefined);
  const { agency } = useCart();
  const products = useProducts({ partnerId, categoryId, segmentId, brandId, agencyId: agency.id }, valid && agency.ready);

  const partner = partners.data?.find((p) => p.partnerId === partnerId);
  const missing = !valid || Boolean(partners.data && !partner);
  usePageMeta({
    title: partner ? `${partner.name} | Catálogo` : "Catálogo",
    description: partner ? (partner.description ?? `Productos de ${partner.name} en el catálogo de Distrialdana.`) : undefined,
    skip: missing,
  });
  if (missing) return <NotFoundPage />;

  const line = partner && allLines.data?.find((l) => l.lineId === partner.lineId);
  const categories = lines.data?.find((l) => l.lineId === partner?.lineId)?.categories ?? [];
  const category = categories.find((c) => c.categoryId === categoryId);
  const total = categories.reduce((sum, c) => sum + (c.productCount ?? 0), 0);
  const neighbours = partners.data?.filter((p) => p.lineId === partner?.lineId) ?? [];

  /** Cambia los filtros de la URL; lo que queda en undefined se quita. */
  const filter = (next: { categoria?: number; segmento?: number; marca?: number }) => {
    const search = new URLSearchParams();
    for (const [key, value] of Object.entries(next)) if (value) search.set(key, String(value));
    setParams(search, { replace: true });
  };
  const current = { categoria: categoryId, segmento: segmentId, marca: brandId };

  return (
    <>
      <header className={styles.partnerBand}>
        <Breadcrumbs
          items={[
            { label: "Catálogo", to: "/catalogo" },
            ...(line ? [{ label: line.name, to: `/catalogo/${lineSlug(line)}` }] : []),
            { label: partner?.name ?? "Aliado" },
          ]}
        />
        <div className={styles.partnerBandBody}>
          <span className={styles.partnerBandLogo}>{partner?.logoUrl ? <img src={partner.logoUrl} alt="" /> : <PlaceholderImage />}</span>
          <div>
            <p className={styles.partnerBandEyebrow}>{line ? `Aliado · ${line.name}` : "Aliado"}</p>
            <h1>{partner?.name ?? "Cargando…"}</h1>
            {partner && <p className={styles.partnerBandLead}>{partner.description ?? partner.brands.map((b) => b.name).join(" · ")}</p>}
          </div>
        </div>
      </header>

      {partners.error && <ProblemAlert problem={problemOf(partners.error)} />}

      <div className={styles.partnerLayout}>
        {line && neighbours.length > 0 && <PartnerNav line={line} partners={neighbours} currentId={partnerId} />}

        <div className={styles.partnerMain}>
          {categories.length > 0 && (
            <div className={styles.filters}>
              <div role="group" aria-label="Categorías" className={styles.chips}>
                <button type="button" className={styles.chip} aria-pressed={!categoryId} onClick={() => filter({ marca: brandId })}>
                  Todos{total > 0 && " "}{total > 0 && <span className={styles.chipCount}>{total}</span>}
                </button>
                {categories.map((c) => (
                  <button
                    key={c.categoryId}
                    type="button"
                    className={styles.chip}
                    aria-pressed={c.categoryId === categoryId}
                    onClick={() => filter({ categoria: c.categoryId === categoryId ? undefined : c.categoryId, marca: brandId })}
                  >
                    {c.name}
                    {c.productCount !== undefined && " "}
                    {c.productCount !== undefined && <span className={styles.chipCount}>{c.productCount}</span>}
                  </button>
                ))}
              </div>
              {category && category.segments.length > 1 && (
                <div role="group" aria-label={`Segmentos de ${category.name}`} className={`${styles.chips} ${styles.subChips}`}>
                  {category.segments.map((s) => (
                    <button
                      key={s.segmentId}
                      type="button"
                      className={styles.chip}
                      aria-pressed={s.segmentId === segmentId}
                      onClick={() => filter({ ...current, segmento: s.segmentId === segmentId ? undefined : s.segmentId })}
                    >
                      {s.name}
                    </button>
                  ))}
                </div>
              )}
            </div>
          )}
          {partner && partner.brands.length > 1 && (
            <div role="group" aria-label="Marcas" className={`${styles.chips} ${styles.subChips}`}>
              {partner.brands.map((b) => (
                <button
                  key={b.brandId}
                  type="button"
                  className={styles.chip}
                  aria-pressed={b.brandId === brandId}
                  onClick={() => filter({ ...current, marca: b.brandId === brandId ? undefined : b.brandId })}
                >
                  {b.name}
                </button>
              ))}
            </div>
          )}
          <div className={styles.partnerSearch}>
            <SearchBox />
          </div>

          <ProductGrid products={products} empty="Este aliado todavía no tiene productos con este filtro." />
        </div>

        {allLines.data && line && <LineNav lines={allLines.data} currentId={line.lineId} />}
      </div>
    </>
  );
}

/** Los aliados de la misma línea: columna desde 1100 px y fila que se desplaza de lado por debajo. */
function PartnerNav({ line, partners, currentId }: { line: Line; partners: Partner[]; currentId: number }) {
  return (
    <nav aria-label={`Aliados de ${line.name}`} className={styles.partnerNav}>
      <p className={styles.sideTitle}>{line.name}</p>
      <ul>
        {partners.map((p) => (
          <li key={p.partnerId}>
            <Link to={`/aliados/${p.partnerId}`} aria-current={p.partnerId === currentId ? "page" : undefined}>
              {/* El logo ya viene en /partners: no pide nada más (E.8 del repaso de las pruebas E2E) */}
              <span className={styles.navLogo}>{p.logoUrl ? <img src={p.logoUrl} alt="" loading="lazy" /> : <PlaceholderImage />}</span>
              <span>{p.name}</span>
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  );
}

/** Las tres líneas: a la derecha desde 1100 px y, por debajo, en una fila bajo la de aliados (F.2 del repaso). */
function LineNav({ lines, currentId }: { lines: Line[]; currentId: number }) {
  return (
    <nav aria-label="Líneas del catálogo" className={styles.lineNav}>
      <p className={styles.sideTitle}>Líneas</p>
      <ul>
        {lines.map((l) => (
          <li key={l.lineId}>
            <Link to={`/catalogo/${lineSlug(l)}`} aria-current={l.lineId === currentId ? "true" : undefined}>
              {l.name}
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  );
}
