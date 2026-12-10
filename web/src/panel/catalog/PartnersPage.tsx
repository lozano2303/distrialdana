import type { CatalogSchemas, Problem } from "@distrialdana/api-client";
import { useId, useState, type FormEvent } from "react";

import { api, problemOf } from "../../api/api";
import { Alert, Button, checkClass, ProblemAlert, SelectField, TextAreaField, TextField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import adminStyles from "./CatalogAdmin.module.css";
import { AddByName, CatalogHeader, StateBadge, useRefreshCatalog } from "./CatalogAdminParts";
import { PlaceholderLogo } from "./PlaceholderLogo";
import { useAdminLines, useAdminPartners, type Line, type Partner } from "./queries";
import { uploadCatalogImage, uploadProblem } from "./upload";

type Brand = CatalogSchemas["Brand"];

/**
 * Los aliados por línea, con sus marcas. Nada se borra: un aliado o una marca inactivos se esconden del catálogo
 * público con todos sus productos. No piden If-Match: el último cambio gana y queda en la auditoría.
 */
export function PartnersPage() {
  const lines = useAdminLines();
  const partners = useAdminPartners();
  const [created, setCreated] = useState<string | null>(null);

  return (
    <>
      <CatalogHeader />
      {(lines.error || partners.error) && <ProblemAlert problem={problemOf(lines.error ?? partners.error)} />}
      {(lines.isPending || partners.isPending) && <p>Cargando…</p>}
      {lines.data && partners.data && (
        <>
          <section className={styles.panel} aria-labelledby="new-partner">
            <h2 id="new-partner">Nuevo aliado</h2>
            {created && <Alert tone="success">Creamos el aliado {created}.</Alert>}
            <PartnerForm lines={lines.data} onDone={(name) => setCreated(name)} />
          </section>
          {lines.data.map((line) => {
            const own = partners.data.filter((p) => p.lineId === line.lineId);
            return (
              <section key={line.lineId} aria-labelledby={`line-${line.lineId}`}>
                <h2 id={`line-${line.lineId}`}>{line.name}</h2>
                {own.length === 0 ? (
                  <p className={styles.muted}>Todavía no hay aliados en esta línea.</p>
                ) : (
                  <div className={adminStyles.cards}>
                    {own.map((partner) => (
                      <PartnerCard key={partner.partnerId} partner={partner} lines={lines.data} />
                    ))}
                  </div>
                )}
              </section>
            );
          })}
        </>
      )}
    </>
  );
}

function PartnerCard({ partner, lines }: { partner: Partner; lines: Line[] }) {
  const refresh = useRefreshCatalog();
  const [editing, setEditing] = useState(false);
  const headingId = useId();

  const addBrand = async (name: string) => {
    const { data, error } = await api.catalog.POST("/partners/{partnerId}/brands", { params: { path: { partnerId: partner.partnerId } }, body: { name } });
    if (!data) throw problemOf(error);
    await refresh();
  };

  return (
    <article className={styles.panel} aria-labelledby={headingId}>
      <div className={adminStyles.cardHead}>
        <span className={adminStyles.logo}>{partner.logoUrl ? <img src={partner.logoUrl} alt="" /> : <PlaceholderLogo />}</span>
        <div>
          <h3 id={headingId}>{partner.name}</h3>
          <p className={adminStyles.meta}>
            <StateBadge active={partner.isActive} />
            {partner.code && <span>Código {partner.code}</span>}
          </p>
        </div>
        {!editing && (
          <Button variant="ghost" onClick={() => setEditing(true)} aria-label={`Editar ${partner.name}`}>
            Editar
          </Button>
        )}
      </div>
      {editing && <PartnerForm partner={partner} lines={lines} onDone={() => setEditing(false)} onCancel={() => setEditing(false)} />}

      <h4>Marcas</h4>
      {partner.brands.length === 0 ? (
        <p className={styles.muted}>Sin marcas. Un producto necesita una marca activa.</p>
      ) : (
        <ul className={adminStyles.list}>
          {partner.brands.map((brand) => (
            <BrandRow key={brand.brandId} brand={brand} />
          ))}
        </ul>
      )}
      <AddByName label="Nueva marca" button="Agregar la marca" onAdd={addBrand} />
    </article>
  );
}

/** Una marca: renombrarla o activarla y desactivarla (sus productos salen o vuelven al catálogo). */
function BrandRow({ brand }: { brand: Brand }) {
  const refresh = useRefreshCatalog();
  const [renaming, setRenaming] = useState(false);
  const [name, setName] = useState(brand.name);
  const [error, setError] = useState<string>();
  const [problem, setProblem] = useState<Problem | null>(null);
  const [busy, setBusy] = useState(false);

  const patch = async (body: { name?: string; isActive?: boolean }) => {
    setProblem(null);
    setBusy(true);
    const { data, error: failure } = await api.catalog.PATCH("/brands/{brandId}", { params: { path: { brandId: brand.brandId } }, body });
    setBusy(false);
    if (!data) {
      const found = problemOf(failure);
      if (found.code.endsWith("_name_taken")) setError(found.detail ?? found.title);
      else setProblem(found);
      return;
    }
    setRenaming(false);
    setError(undefined);
    await refresh();
  };

  const rename = (event: FormEvent) => {
    event.preventDefault();
    if (!name.trim()) return setError("Escribe el nombre.");
    if (name.trim() === brand.name) return setRenaming(false);
    void patch({ name: name.trim() });
  };

  return (
    <li className={adminStyles.row}>
      <ProblemAlert problem={problem} />
      {renaming ? (
        <form onSubmit={rename} noValidate aria-label={`Renombrar ${brand.name}`} className={adminStyles.inlineForm}>
          <TextField label="Nombre de la marca" maxLength={80} value={name} onChange={(event) => setName(event.target.value)} error={error} />
          <div className={`${styles.field} ${styles.actions}`}>
            <Button type="submit" disabled={busy}>
              Guardar
            </Button>
            <Button variant="secondary" onClick={() => setRenaming(false)}>
              Cancelar
            </Button>
          </div>
        </form>
      ) : (
        <>
          <span>
            {brand.name} <StateBadge active={brand.isActive} female />
          </span>
          <span className={styles.nowrap}>
            <Button variant="ghost" onClick={() => setRenaming(true)} aria-label={`Renombrar ${brand.name}`}>
              Renombrar
            </Button>
            <Button variant="ghost" disabled={busy} onClick={() => void patch({ isActive: !brand.isActive })} aria-label={`${brand.isActive ? "Desactivar" : "Activar"} ${brand.name}`}>
              {brand.isActive ? "Desactivar" : "Activar"}
            </Button>
          </span>
        </>
      )}
    </li>
  );
}

/** Crear un aliado (sin {@code partner}) o cambiarlo. El logo se sube convertido a WebP antes de guardar. */
function PartnerForm({ partner, lines, onDone, onCancel }: { partner?: Partner; lines: Line[]; onDone: (name: string) => void; onCancel?: () => void }) {
  const refresh = useRefreshCatalog();
  const logoId = useId();
  const [name, setName] = useState(partner?.name ?? "");
  const [lineId, setLineId] = useState(partner ? String(partner.lineId) : "");
  const [code, setCode] = useState(partner?.code ?? "");
  const [description, setDescription] = useState(partner?.description ?? "");
  const [logo, setLogo] = useState<File | null>(null);
  const [removeLogo, setRemoveLogo] = useState(false);
  const [isActive, setActive] = useState(partner?.isActive ?? true);
  const [errors, setErrors] = useState<{ name?: string; lineId?: string; code?: string }>({});
  const [problem, setProblem] = useState<Problem | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setProblem(null);
    const found = { name: name.trim() ? undefined : "Escribe el nombre del aliado.", lineId: lineId ? undefined : "Elige la línea." };
    setErrors(found);
    if (found.name || found.lineId) return;
    setBusy(true);
    try {
      const logoFileId = logo ? (await uploadCatalogImage(logo)).fileId : undefined;
      if (!partner) {
        const body: CatalogSchemas["PartnerInput"] = { name: name.trim(), lineId: Number(lineId) };
        if (code.trim()) body.code = code.trim();
        if (description.trim()) body.description = description.trim();
        if (logoFileId) body.logoFileId = logoFileId;
        const { data, error } = await api.catalog.POST("/partners", { body });
        if (!data) throw problemOf(error);
        setName("");
        setLineId("");
        setCode("");
        setDescription("");
        setLogo(null);
      } else {
        // Solo lo que cambió: null en logoFileId quita el logo
        const body: CatalogSchemas["PartnerPatch"] = {};
        if (name.trim() !== partner.name) body.name = name.trim();
        if (Number(lineId) !== partner.lineId) body.lineId = Number(lineId);
        if (code.trim() !== (partner.code ?? "")) body.code = code.trim();
        // Vacía la quita
        if (description.trim() !== (partner.description ?? "")) body.description = description.trim() || null;
        if (logoFileId) body.logoFileId = logoFileId;
        else if (removeLogo && partner.logoFileId) body.logoFileId = null;
        if (isActive !== partner.isActive) body.isActive = isActive;
        if (Object.keys(body).length > 0) {
          const { data, error } = await api.catalog.PATCH("/partners/{partnerId}", { params: { path: { partnerId: partner.partnerId } }, body });
          if (!data) throw problemOf(error);
        }
      }
      await refresh();
      onDone(name.trim());
    } catch (failure) {
      const found = uploadProblem(failure);
      if (found.code === "partner_name_taken") setErrors({ name: found.detail ?? found.title });
      else if (found.code === "partner_code_taken") setErrors({ code: found.detail ?? found.title });
      else setProblem(found);
    } finally {
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate aria-label={partner ? `Editar ${partner.name}` : "Nuevo aliado"}>
      <div className={styles.filters}>
        <TextField label="Nombre" maxLength={120} value={name} onChange={(event) => setName(event.target.value)} error={errors.name} />
        <SelectField label="Línea" value={lineId} onChange={(event) => setLineId(event.target.value)} error={errors.lineId}>
          <option value="">Elige la línea</option>
          {lines.map((line) => (
            <option key={line.lineId} value={line.lineId}>
              {line.name}
            </option>
          ))}
        </SelectField>
        <TextField label="Código (opcional)" maxLength={30} value={code} onChange={(event) => setCode(event.target.value)} error={errors.code} />
      </div>
      <TextAreaField
        label="Descripción (opcional)"
        hint="Una línea sobre el aliado para la franja de su página. Si no hay, se ven sus marcas."
        maxLength={200}
        rows={2}
        value={description}
        onChange={(event) => setDescription(event.target.value)}
      />
      <div className={styles.field}>
        <label htmlFor={logoId} className={adminStyles.label}>
          {partner?.logoFileId ? "Cambiar el logo (opcional)" : "Logo (opcional)"}
        </label>
        <input id={logoId} type="file" accept="image/png,image/jpeg,image/webp" className={adminStyles.fileInput} onChange={(event) => setLogo(event.target.files?.[0] ?? null)} />
        <span className={adminStyles.hint}>Se convierte a WebP de máximo 700 × 700 antes de subirlo.</span>
      </div>
      {partner?.logoFileId && !logo && (
        <label className={checkClass}>
          <input type="checkbox" checked={removeLogo} onChange={(event) => setRemoveLogo(event.target.checked)} />
          Quitar el logo
        </label>
      )}
      {partner && (
        <label className={checkClass}>
          <input type="checkbox" checked={isActive} onChange={(event) => setActive(event.target.checked)} />
          Activo
        </label>
      )}
      {partner && partner.isActive && !isActive && <Alert tone="info">Al desactivarlo, sus productos salen del catálogo público.</Alert>}
      {/* Junto al botón, que es donde mira quien acaba de guardar (un logo que no sirve, por ejemplo) */}
      <ProblemAlert problem={problem} />
      <div className={styles.actions}>
        <Button type="submit" disabled={busy}>
          {busy ? "Guardando…" : partner ? "Guardar los cambios" : "Crear el aliado"}
        </Button>
        {onCancel && (
          <Button variant="secondary" onClick={onCancel}>
            Cancelar
          </Button>
        )}
      </div>
    </form>
  );
}
