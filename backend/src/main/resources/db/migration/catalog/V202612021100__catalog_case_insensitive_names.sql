-- Los nombres no se repiten sin importar mayúsculas, como ya revisa CatalogAdminService con lower(name) (hallazgo B-02
-- de la revisión técnica, 2026-12-02). Los índices distinguían mayúsculas: "Galletas" y "galletas" creados a la vez
-- pasaban los dos. Ahora la base rechaza el segundo y la API responde 409 (B-01).

DROP INDEX "catalog"."uq_category_line_name";
CREATE UNIQUE INDEX "uq_category_line_name" ON "catalog"."category" ("product_line_id", lower("name"));

DROP INDEX "catalog"."uq_segment_category_name";
CREATE UNIQUE INDEX "uq_segment_category_name" ON "catalog"."segment" ("category_id", lower("name"));

DROP INDEX "catalog"."uq_partner_name";
CREATE UNIQUE INDEX "uq_partner_name" ON "catalog"."partner" (lower("name"));

DROP INDEX "catalog"."uq_brand_partner_name";
CREATE UNIQUE INDEX "uq_brand_partner_name" ON "catalog"."brand" ("partner_id", lower("name"));
