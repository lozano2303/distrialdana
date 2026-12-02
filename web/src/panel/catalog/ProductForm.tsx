import type { CatalogSchemas, Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent, type ReactNode } from "react";
import { useNavigate } from "react-router";

import { api, problemOf } from "../../api/api";
import { Alert, Button, ProblemAlert, SelectField, TextAreaField, TextField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import { adminKeys, slugify, useAdminLines, useAdminPartners, useSaveVersion, type Product } from "./queries";

interface Errors {
  brandId?: string;
  segmentId?: string;
  slug?: string;
}

// Los códigos de negocio que se refieren a un campo (CatalogAdminService)
const FIELD_BY_CODE: Record<string, keyof Errors> = {
  product_slug_taken: "slug",
  unknown_brand: "brandId",
  unknown_segment: "segmentId",
};
const FIELDS: (keyof Errors)[] = ["brandId", "segmentId", "slug"];

/**
 * Crear un producto (sin {@code product}) o cambiar sus datos. Al editar, solo manda lo que cambió, con el If-Match de
 * la versión que se leyó; si alguien lo cambió entre tanto (412), avisa con {@code onStale} para recargarlo.
 */
export function ProductForm({ product, etag, onStale, children }: { product?: Product; etag?: string; onStale?: () => void; children?: ReactNode }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const saveVersion = useSaveVersion(product?.productId ?? "");
  const lines = useAdminLines();
  const partners = useAdminPartners();

  const [brandId, setBrandId] = useState(product ? String(product.brand.brandId) : "");
  const [segmentId, setSegmentId] = useState(product ? String(product.segmentId) : "");
  const [name, setName] = useState(product?.commercialName ?? "");
  const [slug, setSlug] = useState(product?.slug ?? "");
  // Al crear, la dirección sigue al nombre hasta que alguien la escriba a mano
  const [slugTouched, setSlugTouched] = useState(Boolean(product));
  const [description, setDescription] = useState(product?.description ?? "");
  const [errors, setErrors] = useState<Errors>({});
  const [problem, setProblem] = useState<Problem | null>(null);
  const [done, setDone] = useState(false);
  const [busy, setBusy] = useState(false);

  const changeName = (value: string) => {
    setName(value);
    if (!slugTouched) setSlug(slugify(value));
  };

  const fail = (error: unknown) => {
    const failure = problemOf(error);
    const field = FIELD_BY_CODE[failure.code];
    const own = (failure.errors ?? []).filter((e) => (FIELDS as string[]).includes(e.field));
    if (field) setErrors({ [field]: failure.detail ?? failure.title });
    else if (own.length > 0) setErrors(Object.fromEntries(own.map((e) => [e.field, e.message])));
    else if (failure.status === 412 && onStale) onStale();
    else setProblem(failure);
  };

  const save = async (event: FormEvent) => {
    event.preventDefault();
    setProblem(null);
    setDone(false);
    const found: Errors = {
      brandId: brandId ? undefined : "Elige la marca.",
      segmentId: segmentId ? undefined : "Elige el segmento.",
      slug: slugify(slug) === slug && slug ? undefined : "Solo minúsculas sin tildes, números y guiones, por ejemplo galletas-de-avena.",
    };
    setErrors(found);
    if (found.brandId || found.segmentId || found.slug) return;
    setBusy(true);

    if (!product) {
      const body: CatalogSchemas["ProductInput"] = { brandId: Number(brandId), segmentId: Number(segmentId), slug };
      if (name.trim()) body.commercialName = name.trim();
      if (description.trim()) body.description = description.trim();
      const { data, error } = await api.catalog.POST("/products", { body });
      setBusy(false);
      if (!data) return fail(error);
      await queryClient.invalidateQueries({ queryKey: adminKeys.all });
      navigate(`/panel/catalogo/productos/${data.productId}`, { state: { created: true } });
      return;
    }

    // Solo lo que cambió: ProductPatch deja igual lo que no viene, y null quita el nombre o la descripción
    const patch: CatalogSchemas["ProductPatch"] = {};
    if (Number(brandId) !== product.brand.brandId) patch.brandId = Number(brandId);
    if (Number(segmentId) !== product.segmentId) patch.segmentId = Number(segmentId);
    if (name.trim() !== (product.commercialName ?? "")) patch.commercialName = name.trim() || null;
    if (slug !== product.slug) patch.slug = slug;
    if (description.trim() !== (product.description ?? "")) patch.description = description.trim() || null;
    if (Object.keys(patch).length === 0) {
      setBusy(false);
      return;
    }
    const { data, error, response } = await api.catalog.PATCH("/products/{productId}", {
      params: { path: { productId: product.productId }, header: { "If-Match": etag ?? "" } },
      body: patch,
    });
    setBusy(false);
    if (!data) return fail(error);
    saveVersion(() => data, response.headers.get("ETag"));
    setDone(true);
  };

  return (
    <section className={styles.panel} aria-labelledby="product-form">
      <h2 id="product-form">{product ? "Datos del producto" : "Nuevo producto"}</h2>
      {children}
      {done && <Alert tone="success">Guardamos el producto.</Alert>}
      <ProblemAlert problem={problem} />
      {(lines.error || partners.error) && <ProblemAlert problem={problemOf(lines.error ?? partners.error)} />}
      <form onSubmit={save} noValidate>
        <SelectField label="Marca" value={brandId} onChange={(event) => setBrandId(event.target.value)} error={errors.brandId}>
          <option value="">Elige la marca</option>
          {partners.data?.map((partner) => (
            <optgroup key={partner.partnerId} label={partner.isActive ? partner.name : `${partner.name} (inactivo)`}>
              {partner.brands.map((brand) => (
                <option key={brand.brandId} value={brand.brandId}>
                  {brand.isActive ? brand.name : `${brand.name} (inactiva)`}
                </option>
              ))}
            </optgroup>
          ))}
        </SelectField>
        <SelectField label="Segmento" value={segmentId} onChange={(event) => setSegmentId(event.target.value)} error={errors.segmentId}>
          <option value="">Elige el segmento</option>
          {lines.data?.flatMap((line) =>
            line.categories.map((category) => (
              <optgroup key={category.categoryId} label={`${line.name} › ${category.name}${category.isActive ? "" : " (inactiva)"}`}>
                {category.segments.map((segment) => (
                  <option key={segment.segmentId} value={segment.segmentId}>
                    {segment.isActive ? segment.name : `${segment.name} (inactivo)`}
                  </option>
                ))}
              </optgroup>
            )),
          )}
        </SelectField>
        <TextField
          label="Nombre comercial"
          maxLength={150}
          value={name}
          onChange={(event) => changeName(event.target.value)}
          hint="Si lo dejas vacío, se muestra el nombre corto de la primera presentación."
        />
        <TextField
          label="Dirección (slug)"
          maxLength={180}
          value={slug}
          onChange={(event) => {
            setSlugTouched(true);
            setSlug(event.target.value);
          }}
          error={errors.slug}
          hint={product ? "Cambiarla rompe los enlaces que ya se compartieron." : "Sale del nombre; puedes cambiarla."}
        />
        <TextAreaField label="Descripción" rows={4} maxLength={2000} value={description} onChange={(event) => setDescription(event.target.value)} />
        <div className={styles.actions}>
          <Button type="submit" disabled={busy}>
            {busy ? "Guardando…" : product ? "Guardar los cambios" : "Crear el producto"}
          </Button>
        </div>
      </form>
    </section>
  );
}
