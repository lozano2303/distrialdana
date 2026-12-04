import { useState } from "react";
import { useParams } from "react-router";

import { problemOf } from "../api/api";
import { ProblemAlert } from "../components/ui";
import { usePageMeta } from "../layout/usePageMeta";
import { NotFoundPage } from "../pages/HomePage";
import styles from "./Catalog.module.css";
import { Breadcrumbs, ProductGrid, SearchBox } from "./CatalogParts";
import { lineSlug } from "./lines";
import { useLines, usePartners, useProducts } from "./queries";

/**
 * El catálogo de un aliado (/aliados/{id}): sus productos, filtrados por categoría y luego por segmento. Las
 * categorías salen de /lines?partnerId: solo las que tienen productos de este aliado.
 */
export function PartnerPage() {
  const partnerId = Number(useParams().partnerId);
  const valid = Number.isInteger(partnerId) && partnerId > 0;
  const partners = usePartners();
  const lines = useLines(valid ? partnerId : undefined);
  const [categoryId, setCategoryId] = useState<number>();
  const [segmentId, setSegmentId] = useState<number>();
  const products = useProducts({ partnerId, categoryId, segmentId }, valid);

  const partner = partners.data?.find((p) => p.partnerId === partnerId);
  const missing = !valid || Boolean(partners.data && !partner);
  usePageMeta({
    title: partner ? `${partner.name} | Catálogo` : "Catálogo",
    description: partner ? `Productos de ${partner.name} en el catálogo de Distrialdana.` : undefined,
    skip: missing,
  });
  if (missing) return <NotFoundPage />;

  const line = lines.data?.[0];
  const categories = line?.categories ?? [];
  const category = categories.find((c) => c.categoryId === categoryId);

  const pickCategory = (id: number) => {
    setCategoryId(id === categoryId ? undefined : id);
    setSegmentId(undefined);
  };

  return (
    <>
      <Breadcrumbs
        items={[
          { label: "Catálogo", to: "/catalogo" },
          ...(line ? [{ label: line.name, to: `/catalogo/${lineSlug(line)}` }] : []),
          { label: partner?.name ?? "Aliado" },
        ]}
      />
      <header className={styles.pageHeader}>
        <h1>{partner?.name ?? "Cargando…"}</h1>
        {partner && partner.brands.length > 0 && <p className={styles.lead}>{partner.brands.map((b) => b.name).join(" · ")}</p>}
        <SearchBox />
      </header>

      {partners.error && <ProblemAlert problem={problemOf(partners.error)} />}

      {categories.length > 0 && (
        <div className={styles.filters}>
          <div role="group" aria-label="Categorías" className={styles.chips}>
            {categories.map((c) => (
              <button key={c.categoryId} type="button" className={styles.chip} aria-pressed={c.categoryId === categoryId} onClick={() => pickCategory(c.categoryId)}>
                {c.name}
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
                  onClick={() => setSegmentId(s.segmentId === segmentId ? undefined : s.segmentId)}
                >
                  {s.name}
                </button>
              ))}
            </div>
          )}
        </div>
      )}

      <ProductGrid products={products} empty="Este aliado todavía no tiene productos con este filtro." />
    </>
  );
}
