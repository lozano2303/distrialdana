import type { CatalogSchemas, Problem } from "@distrialdana/api-client";
import { useState, type FormEvent } from "react";

import { api, problemOf } from "../../api/api";
import { Button, ProblemAlert, TextField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import { useSaveVersion, type Presentation, type Versioned } from "./queries";

interface Draft {
  reference: string;
  shortName: string;
  packaging: string;
  unitsPerBox: string;
}

const EMPTY: Draft = { reference: "", shortName: "", packaging: "", unitsPerBox: "" };

const draftOf = (p: Presentation): Draft => ({ reference: p.reference, shortName: p.shortName, packaging: p.packaging ?? "", unitsPerBox: String(p.unitsPerBox) });

/** Lo que falta en el borrador, para decirlo junto a cada campo. */
function check(draft: Draft): Partial<Record<keyof Draft, string>> {
  const units = Number(draft.unitsPerBox);
  return {
    reference: draft.reference.trim() ? undefined : "Escribe la referencia.",
    shortName: draft.shortName.trim() ? undefined : "Escribe el nombre corto.",
    unitsPerBox: Number.isInteger(units) && units > 0 ? undefined : "Un número entero mayor que cero.",
  };
}

// Los códigos de negocio que se refieren a un campo (CatalogAdminService)
const FIELD_BY_CODE: Record<string, keyof Draft> = { presentation_reference_taken: "reference" };

/**
 * Las presentaciones del producto (las cajas que se venden). Se crean a mano mientras no exista la importación del ERP;
 * el stock no se edita aquí. Cada cambio pide el If-Match del producto y deja la versión nueva para el siguiente.
 */
export function PresentationsSection({ versioned, onStale }: { versioned: Versioned; onStale: () => void }) {
  const { product, etag } = versioned;
  const saveVersion = useSaveVersion(product.productId);
  const [draft, setDraft] = useState<Draft>(EMPTY);
  const [errors, setErrors] = useState<Partial<Record<keyof Draft, string>>>({});
  const [editing, setEditing] = useState<string | null>(null);
  const [problem, setProblem] = useState<Problem | null>(null);
  const [busy, setBusy] = useState(false);

  const fail = (error: unknown, setFieldErrors: (e: Partial<Record<keyof Draft, string>>) => void) => {
    const failure = problemOf(error);
    const field = FIELD_BY_CODE[failure.code];
    if (field) setFieldErrors({ [field]: failure.detail ?? failure.title });
    else if (failure.status === 412) onStale();
    else setProblem(failure);
  };

  const add = async (event: FormEvent) => {
    event.preventDefault();
    setProblem(null);
    const found = check(draft);
    setErrors(found);
    if (Object.values(found).some(Boolean)) return;
    setBusy(true);
    const body: CatalogSchemas["PresentationInput"] = {
      reference: draft.reference.trim(),
      shortName: draft.shortName.trim(),
      unitsPerBox: Number(draft.unitsPerBox),
      sortOrder: Math.max(0, ...product.presentations.map((p) => p.sortOrder ?? 0)) + 1,
    };
    if (draft.packaging.trim()) body.packaging = draft.packaging.trim();
    const { data, error, response } = await api.catalog.POST("/products/{productId}/presentations", {
      params: { path: { productId: product.productId }, header: { "If-Match": etag } },
      body,
    });
    setBusy(false);
    if (!data) return fail(error, setErrors);
    saveVersion((current) => ({ ...current, presentations: [...current.presentations, data] }), response.headers.get("ETag"));
    setDraft(EMPTY);
  };

  const update = async (presentation: Presentation, patch: CatalogSchemas["PresentationPatch"], onFieldErrors = (e: Partial<Record<keyof Draft, string>>) => setErrors(e)) => {
    setProblem(null);
    setBusy(true);
    const { data, error, response } = await api.catalog.PATCH("/presentations/{presentationId}", {
      params: { path: { presentationId: presentation.presentationId }, header: { "If-Match": etag } },
      body: patch,
    });
    setBusy(false);
    if (!data) {
      fail(error, onFieldErrors);
      return false;
    }
    saveVersion(
      (current) => ({ ...current, presentations: current.presentations.map((p) => (p.presentationId === data.presentationId ? data : p)) }),
      response.headers.get("ETag"),
    );
    return true;
  };

  const sorted = [...product.presentations].sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0));

  return (
    <section className={styles.panel} aria-labelledby="presentations">
      <h2 id="presentations">Presentaciones</h2>
      <p className={styles.muted}>
        Sin stock hasta que lo traiga el ERP: una presentación nueva sale agotada. El producto solo aparece en el catálogo si tiene al menos una presentación activa.
      </p>
      <ProblemAlert problem={problem} />
      {sorted.length > 0 && (
        <div className={styles.tableWrap}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">Nombre corto</th>
                <th scope="col">Referencia</th>
                <th scope="col">Empaque</th>
                <th scope="col">Unidades por caja</th>
                <th scope="col">Estado</th>
                <th scope="col">
                  <span className="visually-hidden">Acciones</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {sorted.map((presentation) =>
                editing === presentation.presentationId ? (
                  <tr key={presentation.presentationId}>
                    <td colSpan={6}>
                      <EditPresentation
                        presentation={presentation}
                        busy={busy}
                        onCancel={() => setEditing(null)}
                        onSave={async (patch, onFieldErrors) => {
                          if (await update(presentation, patch, onFieldErrors)) setEditing(null);
                        }}
                      />
                    </td>
                  </tr>
                ) : (
                  <tr key={presentation.presentationId}>
                    <td>{presentation.shortName}</td>
                    <td>{presentation.reference}</td>
                    <td>{presentation.packaging ?? "—"}</td>
                    <td>{presentation.unitsPerBox}</td>
                    <td>
                      <span className={`${styles.badge} ${presentation.isActive ? styles.active : styles.neutral}`}>{presentation.isActive ? "Activa" : "Inactiva"}</span>
                    </td>
                    <td className={styles.nowrap}>
                      <Button variant="ghost" onClick={() => setEditing(presentation.presentationId)} aria-label={`Editar ${presentation.shortName}`}>
                        Editar
                      </Button>
                      <Button
                        variant="ghost"
                        disabled={busy}
                        onClick={() => void update(presentation, { isActive: !presentation.isActive })}
                        aria-label={`${presentation.isActive ? "Desactivar" : "Activar"} ${presentation.shortName}`}
                      >
                        {presentation.isActive ? "Desactivar" : "Activar"}
                      </Button>
                    </td>
                  </tr>
                ),
              )}
            </tbody>
          </table>
        </div>
      )}

      <h3>Nueva presentación</h3>
      <form onSubmit={add} noValidate className={styles.filters}>
        <PresentationFields draft={draft} errors={errors} onChange={setDraft} />
        <div className={styles.field}>
          <Button type="submit" disabled={busy}>
            {busy ? "Guardando…" : "Agregar la presentación"}
          </Button>
        </div>
      </form>
    </section>
  );
}

function PresentationFields({ draft, errors, onChange }: { draft: Draft; errors: Partial<Record<keyof Draft, string>>; onChange: (draft: Draft) => void }) {
  const set = (key: keyof Draft) => (event: { target: { value: string } }) => onChange({ ...draft, [key]: event.target.value });
  return (
    <>
      <TextField label="Referencia" maxLength={30} value={draft.reference} onChange={set("reference")} error={errors.reference} />
      <TextField label="Nombre corto" maxLength={150} value={draft.shortName} onChange={set("shortName")} error={errors.shortName} />
      <TextField label="Empaque (opcional)" maxLength={120} value={draft.packaging} onChange={set("packaging")} placeholder="Ej.: bolsa de 100 unidades" />
      <TextField label="Unidades por caja" type="number" min={1} step={1} inputMode="numeric" value={draft.unitsPerBox} onChange={set("unitsPerBox")} error={errors.unitsPerBox} />
    </>
  );
}

/** Cambiar los datos de una presentación: solo manda lo que cambió. */
function EditPresentation({
  presentation,
  busy,
  onCancel,
  onSave,
}: {
  presentation: Presentation;
  busy: boolean;
  onCancel: () => void;
  onSave: (patch: CatalogSchemas["PresentationPatch"], onFieldErrors: (e: Partial<Record<keyof Draft, string>>) => void) => Promise<void>;
}) {
  const [draft, setDraft] = useState(draftOf(presentation));
  const [errors, setErrors] = useState<Partial<Record<keyof Draft, string>>>({});

  const save = async (event: FormEvent) => {
    event.preventDefault();
    const found = check(draft);
    setErrors(found);
    if (Object.values(found).some(Boolean)) return;
    const before = draftOf(presentation);
    const patch: CatalogSchemas["PresentationPatch"] = {};
    if (draft.reference.trim() !== before.reference) patch.reference = draft.reference.trim();
    if (draft.shortName.trim() !== before.shortName) patch.shortName = draft.shortName.trim();
    if (draft.packaging.trim() !== before.packaging) patch.packaging = draft.packaging.trim() || null;
    if (Number(draft.unitsPerBox) !== presentation.unitsPerBox) patch.unitsPerBox = Number(draft.unitsPerBox);
    if (Object.keys(patch).length === 0) return onCancel();
    await onSave(patch, setErrors);
  };

  return (
    <form onSubmit={save} noValidate aria-label={`Editar ${presentation.shortName}`} className={styles.filters}>
      <PresentationFields draft={draft} errors={errors} onChange={setDraft} />
      <div className={`${styles.field} ${styles.actions}`}>
        <Button type="submit" disabled={busy}>
          Guardar
        </Button>
        <Button variant="secondary" onClick={onCancel}>
          Cancelar
        </Button>
      </div>
    </form>
  );
}
