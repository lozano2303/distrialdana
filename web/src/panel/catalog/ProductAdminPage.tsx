import type { Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useLocation, useParams } from "react-router";

import { api, problemOf } from "../../api/api";
import { Alert, Button, ProblemAlert } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import { ImagesSection } from "./ImagesSection";
import { PresentationsSection } from "./PresentationsSection";
import { ProductForm } from "./ProductForm";
import { adminKeys, useAdminProduct, useSaveVersion, type Versioned } from "./queries";

/**
 * Un producto en el panel: sus datos, si está activo, sus presentaciones y sus imágenes. Los datos, el estado y las
 * presentaciones comparten la versión del producto (If-Match); las imágenes no la piden.
 */
export function ProductAdminPage() {
  const { productId = "" } = useParams();
  const product = useAdminProduct(productId);
  const queryClient = useQueryClient();
  const location = useLocation();
  const created = (location.state as { created?: boolean } | null)?.created;
  // Tras un 412 se vuelve a leer el producto y se reinician los formularios con lo que hay ahora
  const [staleCount, setStaleCount] = useState(0);
  const onStale = () => void queryClient.invalidateQueries({ queryKey: adminKeys.product(productId) }).then(() => setStaleCount((n) => n + 1));
  const staleNotice = staleCount > 0 && <Alert tone="info">Alguien cambió este producto mientras lo editabas. Ya lo recargué: revisa y vuelve a guardar.</Alert>;

  return (
    <>
      <p>
        <Link to="/panel/catalogo">← Volver al catálogo</Link>
      </p>
      {product.isPending && <p>Cargando…</p>}
      {product.isError && <ProblemAlert problem={problemOf(product.error)} />}
      {product.data && (
        <>
          <div className={styles.titleRow}>
            <h1>{product.data.product.name}</h1>
            <span className={`${styles.badge} ${product.data.product.isActive ? styles.active : styles.neutral}`}>
              {product.data.product.isActive ? "Activo" : "Inactivo"}
            </span>
          </div>
          {/* Solo sale en el catálogo si está activo y tiene al menos una presentación activa */}
          {product.data.product.isActive && product.data.product.presentations.some((p) => p.isActive) && (
            <p>
              <Link to={`/producto/${product.data.product.slug}`}>Ver en el catálogo público</Link>
            </p>
          )}
          <ProductForm key={`form-${staleCount}`} product={product.data.product} etag={product.data.etag} onStale={onStale}>
            {created && staleCount === 0 && <Alert tone="success">Creamos el producto. Agrégale al menos una presentación para que salga en el catálogo.</Alert>}
            {staleNotice}
          </ProductForm>
          <PresentationsSection key={`presentations-${staleCount}`} versioned={product.data} onStale={onStale} />
          <ImagesSection product={product.data.product} />
          <ActiveSection versioned={product.data} onStale={onStale} />
        </>
      )}
    </>
  );
}

/** Desactivar saca el producto del catálogo público; pide confirmar. Activar no. */
function ActiveSection({ versioned, onStale }: { versioned: Versioned; onStale: () => void }) {
  const { product, etag } = versioned;
  const saveVersion = useSaveVersion(product.productId);
  const [confirming, setConfirming] = useState(false);
  const [problem, setProblem] = useState<Problem | null>(null);
  const [busy, setBusy] = useState(false);

  const toggle = async () => {
    setProblem(null);
    setBusy(true);
    const route = product.isActive ? "/products/{productId}/deactivate" : "/products/{productId}/activate";
    const { error, response } = await api.catalog.POST(route, { params: { path: { productId: product.productId }, header: { "If-Match": etag } } });
    setBusy(false);
    setConfirming(false);
    if (!response.ok) {
      const failure = problemOf(error);
      if (failure.status === 412) onStale();
      else setProblem(failure);
      return;
    }
    saveVersion((current) => ({ ...current, isActive: !product.isActive }), response.headers.get("ETag"));
  };

  return (
    <section className={styles.panel} aria-labelledby="product-state">
      <h2 id="product-state">Estado</h2>
      <ProblemAlert problem={problem} />
      {product.isActive ? (
        confirming ? (
          <Alert tone="info" title="¿Desactivar el producto?">
            Sale del catálogo público y del buscador. Puedes volver a activarlo cuando quieras.
            <div className={styles.actions}>
              <Button onClick={toggle} disabled={busy}>
                {busy ? "Desactivando…" : "Sí, desactivarlo"}
              </Button>
              <Button variant="secondary" onClick={() => setConfirming(false)}>
                Cancelar
              </Button>
            </div>
          </Alert>
        ) : (
          <Button variant="secondary" onClick={() => setConfirming(true)}>
            Desactivar el producto
          </Button>
        )
      ) : (
        <>
          <p className={styles.muted}>No sale en el catálogo público. Para que salga, también necesita al menos una presentación activa.</p>
          <Button onClick={toggle} disabled={busy}>
            {busy ? "Activando…" : "Activar el producto"}
          </Button>
        </>
      )}
    </section>
  );
}
