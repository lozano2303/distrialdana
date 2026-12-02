import type { Problem } from "@distrialdana/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent, type ReactNode } from "react";
import { NavLink } from "react-router";

import { problemOf } from "../../api/api";
import { Button, checkClass, ProblemAlert, TextField } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import adminStyles from "./CatalogAdmin.module.css";
import { adminKeys } from "./queries";

/** El título del catálogo y sus tres pestañas; {@code action} va a la derecha del título (por ejemplo, "Nuevo producto"). */
export function CatalogHeader({ action }: { action?: ReactNode }) {
  return (
    <>
      <div className={styles.titleRow}>
        <h1>Catálogo</h1>
        {action}
      </div>
      <nav aria-label="Secciones del catálogo" className={adminStyles.tabs}>
        <NavLink to="/panel/catalogo" end className={adminStyles.tab}>
          Productos
        </NavLink>
        <NavLink to="/panel/catalogo/aliados" className={adminStyles.tab}>
          Aliados y marcas
        </NavLink>
        <NavLink to="/panel/catalogo/clasificacion" className={adminStyles.tab}>
          Clasificación
        </NavLink>
      </nav>
    </>
  );
}

/** Lo que se marca como viejo tras un cambio: todo el catálogo, también lo que ve el público en esta pestaña. */
export function useRefreshCatalog() {
  const queryClient = useQueryClient();
  return () => queryClient.invalidateQueries({ queryKey: adminKeys.all });
}

/** El nombre repetido (category_name_taken, brand_name_taken, partner_name_taken…) va junto al campo del nombre. */
export const isNameTaken = (problem: Problem) => problem.code.endsWith("_name_taken");

/** Agregar algo que solo pide el nombre (una marca, una categoría, un segmento). */
export function AddByName({ label, button, onAdd }: { label: string; button: string; onAdd: (name: string) => Promise<unknown> }) {
  const [name, setName] = useState("");
  const [error, setError] = useState<string>();
  const [problem, setProblem] = useState<Problem | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setProblem(null);
    if (!name.trim()) return setError("Escribe el nombre.");
    setError(undefined);
    setBusy(true);
    try {
      await onAdd(name.trim());
      setName("");
    } catch (failure) {
      const found = problemOf(failure);
      if (isNameTaken(found)) setError(found.detail ?? found.title);
      else setProblem(found);
    } finally {
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className={adminStyles.inlineForm}>
      <ProblemAlert problem={problem} />
      <TextField label={label} maxLength={80} value={name} onChange={(event) => setName(event.target.value)} error={error} />
      <div className={styles.field}>
        <Button type="submit" variant="secondary" disabled={busy}>
          {busy ? "Agregando…" : button}
        </Button>
      </div>
    </form>
  );
}

export interface NamedChanges {
  name?: string;
  sortOrder?: number;
  isActive?: boolean;
}

/**
 * Cambiar el nombre, el orden (si lo tiene) y si está activo. Solo manda lo que cambió; el nombre repetido se explica
 * junto al campo. {@code activeLabel} es "Activo" o "Activa", según el género de lo que se edita.
 */
export function NamedEditor({
  title,
  item,
  activeLabel,
  onSave,
  onCancel,
  children,
}: {
  title: string;
  item: { name: string; sortOrder?: number; isActive: boolean };
  activeLabel: string;
  onSave: (changes: NamedChanges) => Promise<unknown>;
  onCancel: () => void;
  children?: ReactNode;
}) {
  const [name, setName] = useState(item.name);
  const [sortOrder, setSortOrder] = useState(item.sortOrder === undefined ? "" : String(item.sortOrder));
  const [isActive, setActive] = useState(item.isActive);
  const [errors, setErrors] = useState<{ name?: string; sortOrder?: string }>({});
  const [problem, setProblem] = useState<Problem | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setProblem(null);
    const order = Number(sortOrder);
    const found = {
      name: name.trim() ? undefined : "Escribe el nombre.",
      sortOrder: item.sortOrder === undefined || (Number.isInteger(order) && order >= 0) ? undefined : "Un número entero desde 0.",
    };
    setErrors(found);
    if (found.name || found.sortOrder) return;
    const changes: NamedChanges = {};
    if (name.trim() !== item.name) changes.name = name.trim();
    if (item.sortOrder !== undefined && order !== item.sortOrder) changes.sortOrder = order;
    if (isActive !== item.isActive) changes.isActive = isActive;
    if (Object.keys(changes).length === 0) return onCancel();
    setBusy(true);
    try {
      await onSave(changes);
    } catch (failure) {
      const problemFound = problemOf(failure);
      if (isNameTaken(problemFound)) setErrors({ name: problemFound.detail ?? problemFound.title });
      else setProblem(problemFound);
    } finally {
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate aria-label={title} className={adminStyles.editor}>
      <ProblemAlert problem={problem} />
      <div className={styles.filters}>
        <TextField label="Nombre" maxLength={80} value={name} onChange={(event) => setName(event.target.value)} error={errors.name} />
        {item.sortOrder !== undefined && (
          <TextField label="Orden" type="number" min={0} step={1} inputMode="numeric" value={sortOrder} onChange={(event) => setSortOrder(event.target.value)} error={errors.sortOrder} />
        )}
      </div>
      {children}
      <label className={checkClass}>
        <input type="checkbox" checked={isActive} onChange={(event) => setActive(event.target.checked)} />
        {activeLabel}
      </label>
      <div className={styles.actions}>
        <Button type="submit" disabled={busy}>
          {busy ? "Guardando…" : "Guardar"}
        </Button>
        <Button variant="secondary" onClick={onCancel}>
          Cancelar
        </Button>
      </div>
    </form>
  );
}

/** "Activo" o "Inactivo" como en el resto del panel. */
export function StateBadge({ active, female = false }: { active: boolean; female?: boolean }) {
  return (
    <span className={`${styles.badge} ${active ? styles.active : styles.neutral}`}>
      {active ? (female ? "Activa" : "Activo") : female ? "Inactiva" : "Inactivo"}
    </span>
  );
}
