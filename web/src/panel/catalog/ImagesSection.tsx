import type { Problem } from "@distrialdana/api-client";
import { useId, useState, type FormEvent } from "react";

import { api, problemOf } from "../../api/api";
import { Alert, Button, ProblemAlert, SelectField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import adminStyles from "./CatalogAdmin.module.css";
import { useSaveVersion, type Product, type ProductImage } from "./queries";
import { ImageConversionError, toWebp } from "./webp";

/**
 * Las imágenes del producto (HU-STO-001). Se suben convertidas a WebP (lo que pide la API), primero a archivos y luego
 * se asocian al producto. La de menor orden es la principal. Retirarla no la borra: queda en la auditoría.
 */
export function ImagesSection({ product }: { product: Product }) {
  const saveVersion = useSaveVersion(product.productId);
  const inputId = useId();
  const [file, setFile] = useState<File | null>(null);
  const [inputKey, setInputKey] = useState(0);
  const [presentationId, setPresentationId] = useState("");
  const [removing, setRemoving] = useState<number | null>(null);
  const [problem, setProblem] = useState<Problem | null>(null);
  const [busy, setBusy] = useState<"upload" | "remove" | null>(null);

  const images = [...product.images].sort((a, b) => a.sortOrder - b.sortOrder || a.imageId - b.imageId);
  const presentationName = (id?: string | null) => product.presentations.find((p) => p.presentationId === id)?.shortName;

  const upload = async (event: FormEvent) => {
    event.preventDefault();
    setProblem(null);
    if (!file) {
      setProblem({ status: 400, code: "missing_file", title: "Elige una imagen", detail: "Puede ser PNG, JPG o WebP." });
      return;
    }
    setBusy("upload");
    try {
      const webp = await toWebp(file);
      const form = new FormData();
      form.append("file", webp, webp.name);
      form.append("category", "catalog_image");
      const stored = await api.files.POST("/uploads", {
        // openapi-fetch manda el FormData tal cual: el navegador pone el límite del multipart
        body: form as unknown as { file: string; category: "catalog_image" },
        bodySerializer: (body) => body as unknown as FormData,
      });
      if (!stored.data) throw problemOf(stored.error);
      const sortOrder = images.length === 0 ? 0 : Math.max(...images.map((i) => i.sortOrder)) + 1;
      const attached = await api.catalog.POST("/products/{productId}/images", {
        params: { path: { productId: product.productId } },
        body: { fileId: stored.data.fileId, sortOrder, ...(presentationId ? { presentationId } : {}) },
      });
      if (!attached.data) throw problemOf(attached.error);
      const image = attached.data;
      saveVersion((current) => ({ ...current, images: [...current.images, image] }), null);
      setFile(null);
      setInputKey((k) => k + 1);
    } catch (error) {
      setProblem(
        error instanceof ImageConversionError ? { status: 0, code: "image_conversion", title: "No pudimos preparar la imagen", detail: error.message } : problemOf(error),
      );
    } finally {
      setBusy(null);
    }
  };

  const remove = async (image: ProductImage) => {
    setProblem(null);
    setBusy("remove");
    const { error, response } = await api.catalog.DELETE("/products/{productId}/images/{imageId}", {
      params: { path: { productId: product.productId, imageId: image.imageId } },
    });
    setBusy(null);
    setRemoving(null);
    if (!response.ok) return setProblem(problemOf(error));
    saveVersion((current) => ({ ...current, images: current.images.filter((i) => i.imageId !== image.imageId) }), null);
  };

  return (
    <section className={styles.panel} aria-labelledby="images">
      <h2 id="images">Imágenes</h2>
      <ProblemAlert problem={problem} />
      {images.length === 0 ? (
        <p className={styles.muted}>Todavía no tiene imágenes: en el catálogo sale un dibujo de caja.</p>
      ) : (
        <ul className={adminStyles.images}>
          {images.map((image, i) => (
            <li key={image.imageId} className={adminStyles.image}>
              <img src={image.url} alt={i === 0 ? "Imagen principal" : `Imagen ${i + 1}`} />
              <span className={adminStyles.imageCaption}>
                {i === 0 ? "Principal" : `Imagen ${i + 1}`}
                {image.presentationId && ` · ${presentationName(image.presentationId) ?? "Presentación"}`}
              </span>
              {removing === image.imageId ? (
                <Alert tone="info">
                  ¿Retirarla? Deja de verse en el catálogo.
                  <span className={styles.actions}>
                    <Button onClick={() => void remove(image)} disabled={busy === "remove"}>
                      Sí, retirarla
                    </Button>
                    <Button variant="secondary" onClick={() => setRemoving(null)}>
                      Cancelar
                    </Button>
                  </span>
                </Alert>
              ) : (
                <Button variant="ghost" onClick={() => setRemoving(image.imageId)} aria-label={`Retirar ${i === 0 ? "la imagen principal" : `la imagen ${i + 1}`}`}>
                  Retirar
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      <p className={styles.muted}>Para cambiar la principal, retírala y sube la nueva: la primera de la lista es la principal.</p>

      <h3>Subir una imagen</h3>
      <form onSubmit={upload} noValidate className={styles.filters}>
        <div className={styles.field}>
          <label htmlFor={inputId} className={adminStyles.label}>
            Imagen (PNG, JPG o WebP)
          </label>
          <input
            key={inputKey}
            id={inputId}
            type="file"
            accept="image/png,image/jpeg,image/webp"
            onChange={(event) => setFile(event.target.files?.[0] ?? null)}
            className={adminStyles.fileInput}
            aria-describedby={`${inputId}-hint`}
          />
          <span id={`${inputId}-hint`} className={adminStyles.hint}>
            Se convierte a WebP de máximo 700 × 700 antes de subirla.
          </span>
        </div>
        {product.presentations.length > 1 && (
          <SelectField label="De qué presentación es" value={presentationId} onChange={(event) => setPresentationId(event.target.value)}>
            <option value="">De todo el producto</option>
            {product.presentations.map((p) => (
              <option key={p.presentationId} value={p.presentationId}>
                {p.shortName}
              </option>
            ))}
          </SelectField>
        )}
        <div className={styles.field}>
          <Button type="submit" disabled={busy === "upload"}>
            {busy === "upload" ? "Subiendo…" : "Subir la imagen"}
          </Button>
        </div>
      </form>
    </section>
  );
}
