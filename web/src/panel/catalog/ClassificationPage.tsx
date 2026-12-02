import type { CatalogSchemas } from "@distrialdana/api-client";
import { useId, useState } from "react";

import { api, problemOf } from "../../api/api";
import { Button, ProblemAlert } from "../../components/ui";
import { panelStyles as styles } from "../PanelLayout";
import adminStyles from "./CatalogAdmin.module.css";
import { AddByName, CatalogHeader, NamedEditor, StateBadge, useRefreshCatalog, type NamedChanges } from "./CatalogAdminParts";
import { useAdminLines, type Line } from "./queries";

type Category = CatalogSchemas["Category"];
type Segment = CatalogSchemas["Segment"];

const nextOrder = (items: { sortOrder?: number }[]) => (items.length === 0 ? 0 : Math.max(...items.map((i) => i.sortOrder ?? 0)) + 1);

/**
 * Las tres líneas con sus categorías y segmentos (línea → categoría → segmento). Las líneas son fijas; lo demás se
 * crea, se renombra, se ordena y se desactiva. Una categoría o un segmento inactivos esconden sus productos.
 */
export function ClassificationPage() {
  const lines = useAdminLines();
  return (
    <>
      <CatalogHeader />
      <p className={styles.muted}>Lo que se desactiva sale del catálogo público con sus productos. El orden define cómo aparecen en el catálogo.</p>
      {lines.error && <ProblemAlert problem={problemOf(lines.error)} />}
      {lines.isPending && <p>Cargando…</p>}
      {lines.data?.map((line) => <LineSection key={line.lineId} line={line} />)}
    </>
  );
}

function LineSection({ line }: { line: Line }) {
  const refresh = useRefreshCatalog();
  const categories = [...line.categories].sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0));

  const addCategory = async (name: string) => {
    const { data, error } = await api.catalog.POST("/categories", { body: { lineId: line.lineId, name, sortOrder: nextOrder(line.categories) } });
    if (!data) throw problemOf(error);
    await refresh();
  };

  return (
    <section className={styles.panel} aria-labelledby={`line-${line.lineId}`}>
      <h2 id={`line-${line.lineId}`}>{line.name}</h2>
      {categories.length === 0 && <p className={styles.muted}>Todavía no tiene categorías.</p>}
      <div className={adminStyles.cards}>
        {categories.map((category) => (
          <CategoryCard key={category.categoryId} category={category} />
        ))}
      </div>
      <AddByName label="Nueva categoría" button="Agregar la categoría" onAdd={addCategory} />
    </section>
  );
}

function CategoryCard({ category }: { category: Category }) {
  const refresh = useRefreshCatalog();
  const headingId = useId();
  const [editing, setEditing] = useState(false);
  const segments = [...category.segments].sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0));

  const save = async (changes: NamedChanges) => {
    const { data, error } = await api.catalog.PATCH("/categories/{categoryId}", { params: { path: { categoryId: category.categoryId } }, body: changes });
    if (!data) throw problemOf(error);
    setEditing(false);
    await refresh();
  };

  const addSegment = async (name: string) => {
    const { data, error } = await api.catalog.POST("/categories/{categoryId}/segments", {
      params: { path: { categoryId: category.categoryId } },
      body: { name, sortOrder: nextOrder(category.segments) },
    });
    if (!data) throw problemOf(error);
    await refresh();
  };

  return (
    <article className={adminStyles.card} aria-labelledby={headingId}>
      <div className={adminStyles.cardHead}>
        <h3 id={headingId}>{category.name}</h3>
        <StateBadge active={category.isActive} female />
        {!editing && (
          <Button variant="ghost" onClick={() => setEditing(true)} aria-label={`Editar ${category.name}`}>
            Editar
          </Button>
        )}
      </div>
      {editing && (
        <NamedEditor
          title={`Editar ${category.name}`}
          item={{ name: category.name, sortOrder: category.sortOrder ?? 0, isActive: category.isActive }}
          activeLabel="Activa"
          onSave={save}
          onCancel={() => setEditing(false)}
        />
      )}
      <h4>Segmentos</h4>
      {segments.length === 0 ? (
        <p className={styles.muted}>Sin segmentos. Un producto necesita un segmento activo.</p>
      ) : (
        <ul className={adminStyles.list}>
          {segments.map((segment) => (
            <SegmentRow key={segment.segmentId} segment={segment} />
          ))}
        </ul>
      )}
      <AddByName label="Nuevo segmento" button="Agregar el segmento" onAdd={addSegment} />
    </article>
  );
}

function SegmentRow({ segment }: { segment: Segment }) {
  const refresh = useRefreshCatalog();
  const [editing, setEditing] = useState(false);

  const save = async (changes: NamedChanges) => {
    const { data, error } = await api.catalog.PATCH("/segments/{segmentId}", { params: { path: { segmentId: segment.segmentId } }, body: changes });
    if (!data) throw problemOf(error);
    setEditing(false);
    await refresh();
  };

  return (
    <li className={adminStyles.row}>
      {editing ? (
        <NamedEditor
          title={`Editar ${segment.name}`}
          item={{ name: segment.name, sortOrder: segment.sortOrder ?? 0, isActive: segment.isActive }}
          activeLabel="Activo"
          onSave={save}
          onCancel={() => setEditing(false)}
        />
      ) : (
        <>
          <span>
            {segment.name} <StateBadge active={segment.isActive} />
          </span>
          <Button variant="ghost" onClick={() => setEditing(true)} aria-label={`Editar ${segment.name}`}>
            Editar
          </Button>
        </>
      )}
    </li>
  );
}
