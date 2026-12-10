// Leer el catálogo descargado con las mismas formas que la API, para que las pantallas no sepan de dónde viene.
// En la copia solo queda lo activo: un producto se ve si existen su marca, su aliado, su segmento, su categoría y su
// línea, y le queda al menos una presentación (lo mismo que la API para el público). Nunca hay precios ni stock.
import type { CatalogSchemas } from "@distrialdana/api-client";

import type { CatalogDb, ImageStore, SqlValue } from "./types";

type Partner = CatalogSchemas["Partner"];
type Segment = CatalogSchemas["Segment"];
type ProductSummary = CatalogSchemas["ProductSummary"];
type ProductPage = { items: ProductSummary[]; page: CatalogSchemas["PageInfo"] };
type Product = CatalogSchemas["Product"];

export interface LocalFilter {
  q?: string;
  partnerId?: number;
  segmentId?: number;
}

/** Los productos que se muestran, con su marca y su aliado. */
export const VISIBLE = `
  select p.product_id, p.slug, p.name, p.description, p.segment_id, b.brand_id, b.name as brand_name,
         pa.partner_id, pa.name as partner_name, c.name as category_name, s.name as segment_name
  from product p
  join brand b on b.brand_id = p.brand_id
  join partner pa on pa.partner_id = b.partner_id
  join line pl on pl.line_id = pa.line_id
  join segment s on s.segment_id = p.segment_id
  join category c on c.category_id = s.category_id
  join line l on l.line_id = c.line_id
  where exists (select 1 from presentation pr where pr.product_id = p.product_id)`;

interface VisibleRow {
  product_id: string;
  slug: string;
  name: string;
  description: string | null;
  segment_id: number;
  brand_id: number;
  brand_name: string;
  partner_id: number;
  partner_name: string;
  category_name: string;
  segment_name: string;
}

/** Cada palabra como prefijo, entre comillas: lo que escriba la persona no se lee como sintaxis de FTS5. */
export function matchQuery(q: string): string | null {
  const words = q
    .split(/[^\p{L}\p{N}]+/u)
    .filter(Boolean)
    .map((word) => `"${word}"*`);
  return words.length ? words.join(" ") : null;
}

export function localCatalog(db: CatalogDb, images: ImageStore) {
  /** La imagen solo si ya está en el dispositivo. */
  const imageUrl = (fileId: string | null, downloaded: number | null) => (fileId && downloaded ? images.uri(fileId) : null);

  return {
    db,

    async partners(): Promise<Partner[]> {
      const rows = await db.getAllAsync<{
        partner_id: number;
        name: string;
        code: string | null;
        line_id: number;
        logo_file_id: string | null;
        downloaded: number | null;
      }>(`
        select pa.partner_id, pa.name, pa.code, pa.line_id, pa.logo_file_id,
               (select 1 from local_image li where li.file_id = pa.logo_file_id) as downloaded
        from partner pa join line l on l.line_id = pa.line_id
        order by l.sort_order, pa.sort_order, pa.name`);
      return rows.map((row) => ({
        partnerId: row.partner_id,
        name: row.name,
        code: row.code,
        lineId: row.line_id,
        logoFileId: row.logo_file_id,
        logoUrl: imageUrl(row.logo_file_id, row.downloaded),
        isActive: true,
        brands: [],
      }));
    },

    /** Los segmentos donde el aliado tiene productos, en el orden de sus categorías. */
    async segments(partnerId: number): Promise<Segment[]> {
      const rows = await db.getAllAsync<{ segment_id: number; name: string; sort_order: number | null }>(
        `select s.segment_id, s.name, s.sort_order
         from segment s join category c on c.category_id = s.category_id
         where s.segment_id in (select segment_id from (${VISIBLE}) v where v.partner_id = ?)
         order by c.sort_order, c.name, s.sort_order, s.name`,
        partnerId,
      );
      return rows.map((row) => ({ segmentId: row.segment_id, name: row.name, sortOrder: row.sort_order ?? 0, isActive: true }));
    },

    /** Una página de productos; con {@code q}, primero lo que más se parece. */
    async products(filter: LocalFilter, page: number, size: number): Promise<ProductPage> {
      const where: string[] = [];
      const params: SqlValue[] = [];
      const match = filter.q ? matchQuery(filter.q) : null;
      if (filter.q && !match) {
        return { items: [], page: { number: page, size, totalElements: 0, totalPages: 0 } };
      }
      if (match) {
        where.push("ps.product_search match ?");
        params.push(match);
      }
      if (filter.partnerId !== undefined) {
        where.push("v.partner_id = ?");
        params.push(filter.partnerId);
      }
      if (filter.segmentId !== undefined) {
        where.push("v.segment_id = ?");
        params.push(filter.segmentId);
      }
      const search = match ? "join product_search ps on ps.product_id = v.product_id" : "";
      const filters = where.length ? `where ${where.join(" and ")}` : "";
      const total =
        (await db.getFirstAsync<{ total: number }>(`select count(*) as total from (${VISIBLE}) v ${search} ${filters}`, ...params))
          ?.total ?? 0;
      const rows = await db.getAllAsync<
        VisibleRow & {
          file_id: string | null;
          main_presentation_id: string | null;
          downloaded: number | null;
          presentations: number;
          main_units_per_box: number | null;
        }
      >(
        `select v.*, i.file_id, i.presentation_id as main_presentation_id,
                (select 1 from local_image li where li.file_id = i.file_id) as downloaded,
                (select count(*) from presentation pr where pr.product_id = v.product_id) as presentations,
                -- La caja de la tarjeta, como la API: la de la presentación de la imagen principal o la primera
                (select pr.units_per_box from presentation pr where pr.product_id = v.product_id
                 order by (pr.presentation_id is i.presentation_id) desc, pr.sort_order, pr.reference limit 1) as main_units_per_box
         from (${VISIBLE}) v ${search}
         left join product_image i on i.image_id = (select x.image_id from product_image x where x.product_id = v.product_id
                                                     order by (x.presentation_id is not null), x.sort_order, x.image_id
                                                     limit 1)
         ${filters}
         order by ${match ? "ps.rank, " : ""}v.name collate nocase, v.product_id
         limit ? offset ?`,
        ...params,
        size,
        page * size,
      );
      // Las miniaturas, como la API: las primeras 3 presentaciones con imagen propia, sin la de la imagen principal, si
      // hay más de una presentación
      const thumbnails = new Map<string, ProductSummary["presentationImages"]>();
      for (const row of rows.filter((item) => item.presentations > 1)) {
        const pictures = await db.getAllAsync<{ presentation_id: string; file_id: string; downloaded: number | null }>(
          `select pr.presentation_id, i.file_id, (select 1 from local_image li where li.file_id = i.file_id) as downloaded
           from presentation pr
           join product_image i on i.image_id = (select x.image_id from product_image x where x.presentation_id = pr.presentation_id
                                                  order by x.sort_order, x.image_id limit 1)
           where pr.product_id = ? and pr.presentation_id is not ?
           order by pr.sort_order, pr.reference
           limit 3`,
          row.product_id,
          row.main_presentation_id,
        );
        thumbnails.set(
          row.product_id,
          pictures.flatMap((picture) => {
            const url = imageUrl(picture.file_id, picture.downloaded);
            return url ? [{ presentationId: picture.presentation_id, url }] : [];
          }),
        );
      }
      return {
        items: rows.map(
          (row): ProductSummary => ({
            productId: row.product_id,
            slug: row.slug,
            name: row.name,
            brandName: row.brand_name,
            partnerName: row.partner_name,
            categoryName: row.category_name,
            segmentName: row.segment_name,
            mainUnitsPerBox: row.main_units_per_box,
            mainImageUrl: imageUrl(row.file_id, row.downloaded),
            mainPresentationId: row.main_presentation_id,
            presentationCount: row.presentations,
            presentationImages: thumbnails.get(row.product_id) ?? [],
            soldOut: false,
            isActive: true,
          }),
        ),
        page: { number: page, size, totalElements: total, totalPages: Math.ceil(total / size) },
      };
    },

    /** El detalle por su URL; null si no está o no se muestra. */
    async productBySlug(slug: string): Promise<Product | null> {
      const row = await db.getFirstAsync<VisibleRow>(`select * from (${VISIBLE}) v where v.slug = ?`, slug);
      if (!row) return null;
      const presentations = await db.getAllAsync<{
        presentation_id: string;
        reference: string;
        short_name: string;
        packaging: string | null;
        units_per_box: number;
        sort_order: number | null;
      }>("select * from presentation where product_id = ? order by sort_order, reference", row.product_id);
      const pictures = await db.getAllAsync<{
        image_id: number;
        file_id: string;
        presentation_id: string | null;
        sort_order: number | null;
      }>(
        `select i.* from product_image i join local_image li on li.file_id = i.file_id
         where i.product_id = ? order by i.sort_order, i.image_id`,
        row.product_id,
      );
      return {
        productId: row.product_id,
        slug: row.slug,
        name: row.name,
        commercialName: row.name,
        description: row.description,
        brand: { brandId: row.brand_id, name: row.brand_name, isActive: true },
        segmentId: row.segment_id,
        isActive: true,
        presentations: presentations.map((presentation) => ({
          presentationId: presentation.presentation_id,
          reference: presentation.reference,
          shortName: presentation.short_name,
          packaging: presentation.packaging,
          unitsPerBox: presentation.units_per_box,
          sortOrder: presentation.sort_order ?? 0,
          soldOut: false,
          availableBoxes: null,
          isActive: true,
        })),
        images: pictures.map((picture) => ({
          imageId: picture.image_id,
          fileId: picture.file_id,
          presentationId: picture.presentation_id,
          url: images.uri(picture.file_id),
          sortOrder: picture.sort_order ?? 0,
        })),
      };
    },
  };
}

export type LocalCatalog = ReturnType<typeof localCatalog>;
