// La copia del catálogo en la tablet (ADR-009): una tabla por entidad de GET /catalog/offline/changes, con lo mismo
// que trae `data`. Lo retirado se borra; lo que queda es lo activo. La búsqueda va en FTS5 sin tildes (TD-028).
import type { CatalogDb, SqlValue } from "./types";

/** Cada entidad: su tabla, su llave y sus columnas con el campo de `data` del que salen. */
const ENTITIES = {
  line: { table: "line", key: "line_id", columns: { line_id: "lineId", code: "code", name: "name", sort_order: "sortOrder" } },
  category: {
    table: "category",
    key: "category_id",
    columns: { category_id: "categoryId", line_id: "lineId", name: "name", sort_order: "sortOrder" },
  },
  segment: {
    table: "segment",
    key: "segment_id",
    columns: { segment_id: "segmentId", category_id: "categoryId", name: "name", sort_order: "sortOrder" },
  },
  partner: {
    table: "partner",
    key: "partner_id",
    columns: {
      partner_id: "partnerId",
      line_id: "lineId",
      code: "code",
      name: "name",
      logo_file_id: "logoFileId",
      sort_order: "sortOrder",
    },
  },
  brand: { table: "brand", key: "brand_id", columns: { brand_id: "brandId", partner_id: "partnerId", name: "name" } },
  product: {
    table: "product",
    key: "product_id",
    columns: {
      product_id: "productId",
      brand_id: "brandId",
      segment_id: "segmentId",
      slug: "slug",
      name: "name",
      description: "description",
    },
  },
  presentation: {
    table: "presentation",
    key: "presentation_id",
    columns: {
      presentation_id: "presentationId",
      product_id: "productId",
      reference: "reference",
      short_name: "shortName",
      packaging: "packaging",
      units_per_box: "unitsPerBox",
      sort_order: "sortOrder",
    },
  },
  product_image: {
    table: "product_image",
    key: "image_id",
    columns: {
      image_id: "imageId",
      product_id: "productId",
      presentation_id: "presentationId",
      file_id: "fileId",
      sort_order: "sortOrder",
    },
  },
} as const;

export type Entity = keyof typeof ENTITIES;

/** Un cambio como lo manda la API. */
export interface Change {
  entity: Entity;
  id: string;
  action: "upsert" | "remove";
  data?: Record<string, unknown> | null;
  changedAt: string;
}

const SCHEMA = `
  pragma journal_mode = delete;
  create table if not exists meta (key text primary key, value text);
  create table if not exists line (line_id integer primary key, code text, name text not null, sort_order integer);
  create table if not exists category (category_id integer primary key, line_id integer, name text not null, sort_order integer);
  create table if not exists segment (segment_id integer primary key, category_id integer, name text not null, sort_order integer);
  create table if not exists partner (partner_id integer primary key, line_id integer, code text, name text not null,
    logo_file_id text, sort_order integer);
  create table if not exists brand (brand_id integer primary key, partner_id integer, name text not null);
  create table if not exists product (product_id text primary key, brand_id integer, segment_id integer, slug text not null,
    name text not null, description text);
  create index if not exists product_slug on product (slug);
  create table if not exists presentation (presentation_id text primary key, product_id text, reference text not null,
    short_name text not null, packaging text, units_per_box integer, sort_order integer);
  create index if not exists presentation_product on presentation (product_id);
  create table if not exists product_image (image_id integer primary key, product_id text, presentation_id text,
    file_id text not null, sort_order integer);
  create index if not exists product_image_product on product_image (product_id);
  create table if not exists file (file_id text primary key, hash text not null, url text not null);
  create table if not exists local_image (file_id text primary key, hash text not null);
  create virtual table if not exists product_search using fts5(product_id unindexed, body,
    tokenize = 'unicode61 remove_diacritics 2');
`;

export async function ensureSchema(db: CatalogDb): Promise<void> {
  await db.execAsync(SCHEMA);
}

/** Aplica los cambios en orden. Aplicar uno otra vez da lo mismo. */
export async function applyChanges(db: CatalogDb, changes: readonly Change[]): Promise<void> {
  for (const change of changes) {
    const entity = ENTITIES[change.entity];
    if (!entity) continue; // Una entidad nueva de la API que esta versión de la app todavía no usa
    if (change.action === "remove" || !change.data) {
      await db.runAsync(`delete from ${entity.table} where ${entity.key} = ?`, change.id);
      continue;
    }
    const data = change.data;
    const columns = Object.keys(entity.columns);
    const values = Object.values(entity.columns).map((field) => toSql(data[field]));
    await db.runAsync(
      `insert or replace into ${entity.table} (${columns.join(", ")}) values (${columns.map(() => "?").join(", ")})`,
      ...values,
    );
  }
}

function toSql(value: unknown): SqlValue {
  if (value === undefined || value === null) return null;
  if (typeof value === "number" || typeof value === "string") return value;
  return String(value);
}

/** Vuelve a armar la búsqueda: nombre, marca, aliado, referencias y nombres cortos de cada producto. */
export async function rebuildSearch(db: CatalogDb): Promise<void> {
  await db.execAsync(`
    delete from product_search;
    insert into product_search (product_id, body)
    select p.product_id,
           p.name || ' ' || coalesce(b.name, '') || ' ' || coalesce(pa.name, '') || ' ' ||
           coalesce((select group_concat(pr.reference || ' ' || pr.short_name, ' ')
                     from presentation pr where pr.product_id = p.product_id), '')
    from product p
    left join brand b on b.brand_id = p.brand_id
    left join partner pa on pa.partner_id = b.partner_id;
  `);
}

export async function getMeta(db: CatalogDb, key: string): Promise<string | null> {
  const row = await db.getFirstAsync<{ value: string | null }>("select value from meta where key = ?", key);
  return row?.value ?? null;
}

export async function setMeta(db: CatalogDb, key: string, value: string | null): Promise<void> {
  if (value === null) {
    await db.runAsync("delete from meta where key = ?", key);
  } else {
    await db.runAsync("insert or replace into meta (key, value) values (?, ?)", key, value);
  }
}
