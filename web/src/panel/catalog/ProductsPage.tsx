import { useState, type FormEvent } from "react";
import { Link } from "react-router";

import { problemOf } from "../../api/api";
import { Button, ProblemAlert, TextField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import { CatalogHeader } from "./CatalogAdminParts";
import { useAdminProducts } from "./queries";

/** La administración del catálogo: los productos, también los inactivos, con búsqueda sin tildes. */
export function ProductsPage() {
  const [draft, setDraft] = useState("");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(0);
  const products = useAdminProducts(q, page);

  const search = (event: FormEvent) => {
    event.preventDefault();
    setQ(draft.trim());
    setPage(0);
  };

  const info = products.data?.page;
  return (
    <>
      <CatalogHeader
        action={
          <Link to="/panel/catalogo/productos/nuevo" className={styles.buttonLink}>
            Nuevo producto
          </Link>
        }
      />
      <p className={styles.muted}>
        Productos, presentaciones e imágenes. Nada se borra: lo que se desactiva sale del catálogo público y queda en la auditoría. El stock solo lo trae el ERP.
      </p>

      <form role="search" className={styles.filters} onSubmit={search}>
        <TextField
          label="Buscar productos"
          type="search"
          placeholder="Nombre, marca, aliado o referencia"
          value={draft}
          maxLength={80}
          onChange={(event) => setDraft(event.target.value)}
        />
        <div className={styles.field}>
          <Button type="submit" variant="secondary">
            Buscar
          </Button>
        </div>
      </form>

      {products.isError && <ProblemAlert problem={problemOf(products.error)} />}
      {products.isPending && <p>Cargando…</p>}
      {products.data?.items.length === 0 && <p className={styles.muted}>{q ? `No hay productos con “${q}”.` : "Todavía no hay productos."}</p>}
      {products.data && products.data.items.length > 0 && (
        <>
          <div className={styles.tableWrap}>
            <table className={styles.table}>
              <thead>
                <tr>
                  <th scope="col">Producto</th>
                  <th scope="col">Aliado</th>
                  <th scope="col">Marca</th>
                  <th scope="col">Estado</th>
                </tr>
              </thead>
              <tbody>
                {products.data.items.map((product) => (
                  <tr key={product.productId}>
                    <td>
                      <Link to={`/panel/catalogo/productos/${product.productId}`}>{product.name}</Link>
                    </td>
                    <td>{product.partnerName}</td>
                    <td>{product.brandName}</td>
                    <td>
                      <span className={`${styles.badge} ${product.isActive ? styles.active : styles.neutral}`}>{product.isActive ? "Activo" : "Inactivo"}</span>
                      {product.soldOut && product.isActive && (
                        <>
                          {" "}
                          <span className={`${styles.badge} ${styles.warn}`}>Agotado</span>
                        </>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {info && info.totalPages > 1 && (
            <nav className={styles.pager} aria-label="Páginas">
              <Button variant="secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>
                Anterior
              </Button>
              <span>
                Página {info.number + 1} de {info.totalPages} · {info.totalElements} productos
              </span>
              <Button variant="secondary" disabled={page + 1 >= info.totalPages} onClick={() => setPage(page + 1)}>
                Siguiente
              </Button>
            </nav>
          )}
        </>
      )}
    </>
  );
}
