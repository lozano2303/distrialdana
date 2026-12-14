import { useSearchParams } from "react-router";

import { useCart } from "../cart/CartProvider";
import { usePageMeta } from "../layout/usePageMeta";
import styles from "./Catalog.module.css";
import { Breadcrumbs, ProductGrid, SearchBox } from "./CatalogParts";
import { useProducts } from "./queries";

/** HU-CAT-003: los resultados de /buscar?q=. Primero lo que coincide en el nombre; el orden lo pone la API. */
export function SearchPage() {
  const q = (useSearchParams()[0].get("q") ?? "").trim().slice(0, 80);
  const { agency } = useCart();
  const products = useProducts({ q, agencyId: agency.id }, q.length > 0 && agency.ready);
  usePageMeta({ title: "Buscar en el catálogo", noindex: true });

  return (
    <>
      <Breadcrumbs items={[{ label: "Catálogo", to: "/catalogo" }, { label: "Buscar" }]} />
      <header className={styles.pageHeader}>
        <h1>{q ? `Resultados para “${q}”` : "Buscar en el catálogo"}</h1>
        <SearchBox key={q} initial={q} />
      </header>
      {q ? (
        <ProductGrid products={products} empty={`No encontramos productos con “${q}”. Prueba con otra palabra o con el nombre del aliado.`} />
      ) : (
        <p className={styles.empty}>Escribe el nombre de un producto, una marca o un aliado. No importan las tildes ni las mayúsculas.</p>
      )}
    </>
  );
}
