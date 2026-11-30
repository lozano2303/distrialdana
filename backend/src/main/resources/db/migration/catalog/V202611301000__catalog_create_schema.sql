-- Módulo catalog: clasificación (línea → categoría → segmento), aliados y marcas, productos, presentaciones,
-- imágenes, stock y reservas. Generado desde distrialdana-docs, 06-data/models/05-catalog.dbml, y ajustado a mano
-- (06-data/migration-strategy.md):
--   - identidad "generated always", como piden las convenciones;
--   - search_key() e índices trigram para buscar con o sin tildes (HU-CAT-003 CA2);
--   - el índice parcial de las reservas que el worker debe vencer.
-- Las tres líneas son parte del modelo y se cargan aquí. Aliados, marcas y productos son datos de la empresa:
-- llegan del ERP o del panel, nunca de una migración (en local y QA hay una semilla ficticia en db/seed).

CREATE SCHEMA "catalog";

-- Igual que locations.search_key(): fijar el diccionario vuelve IMMUTABLE a unaccent() y sirve para un índice.
CREATE FUNCTION "catalog"."search_key"(value text) RETURNS text
  LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
  RETURN lower(public.unaccent('public.unaccent'::regdictionary, value));

COMMENT ON FUNCTION "catalog"."search_key"(text) IS 'Texto en minúsculas y sin tildes, para buscar en el catálogo';

CREATE TYPE "catalog"."reservation_status_enum" AS ENUM ('in_cart', 'in_review');

CREATE TABLE "catalog"."product_line" (
  "product_line_id" smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "code" varchar(30) NOT NULL,
  "name" varchar(60) NOT NULL,
  "sort_order" smallint NOT NULL DEFAULT 0,
  "is_active" boolean NOT NULL DEFAULT true,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "catalog"."category" (
  "category_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "product_line_id" smallint NOT NULL,
  "name" varchar(80) NOT NULL,
  "sort_order" smallint NOT NULL DEFAULT 0,
  "is_active" boolean NOT NULL DEFAULT true,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "catalog"."segment" (
  "segment_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "category_id" bigint NOT NULL,
  "name" varchar(80) NOT NULL,
  "sort_order" smallint NOT NULL DEFAULT 0,
  "is_active" boolean NOT NULL DEFAULT true,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "catalog"."partner" (
  "partner_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "product_line_id" smallint NOT NULL,
  "code" varchar(30),
  "name" varchar(120) NOT NULL,
  "logo_file_id" uuid,
  "sort_order" smallint NOT NULL DEFAULT 0,
  "is_active" boolean NOT NULL DEFAULT true,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "catalog"."brand" (
  "brand_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "partner_id" bigint NOT NULL,
  "name" varchar(120) NOT NULL,
  "is_active" boolean NOT NULL DEFAULT true,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "catalog"."product" (
  "product_id" uuid PRIMARY KEY DEFAULT (uuidv7()),
  "brand_id" bigint NOT NULL,
  "segment_id" bigint NOT NULL,
  "commercial_name" varchar(150),
  "slug" varchar(180) NOT NULL,
  "description" text,
  "is_active" boolean NOT NULL DEFAULT true,
  "version" integer NOT NULL DEFAULT 0,
  "created_by" uuid,
  "updated_by" uuid,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_product_slug_format" CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$')
);

CREATE TABLE "catalog"."presentation" (
  "presentation_id" uuid PRIMARY KEY DEFAULT (uuidv7()),
  "product_id" uuid NOT NULL,
  "reference" varchar(30) NOT NULL,
  "short_name" varchar(150) NOT NULL,
  "packaging" varchar(120),
  "units_per_box" integer NOT NULL,
  "sort_order" smallint NOT NULL DEFAULT 0,
  "is_active" boolean NOT NULL DEFAULT true,
  "version" integer NOT NULL DEFAULT 0,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_presentation_units_per_box_positive" CHECK (units_per_box > 0)
);

CREATE TABLE "catalog"."product_image" (
  "product_image_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "product_id" uuid NOT NULL,
  "presentation_id" uuid,
  "stored_file_id" uuid NOT NULL,
  "sort_order" smallint NOT NULL DEFAULT 0,
  "removed_at" timestamptz,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "catalog"."presentation_stock" (
  "presentation_id" uuid PRIMARY KEY,
  "boxes_in_stock" integer NOT NULL DEFAULT 0,
  "synced_at" timestamptz,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_presentation_stock_not_negative" CHECK (boxes_in_stock >= 0)
);

CREATE TABLE "catalog"."stock_reservation" (
  "stock_reservation_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "presentation_id" uuid NOT NULL,
  "status" "catalog"."reservation_status_enum" NOT NULL DEFAULT 'in_cart',
  "cart_id" uuid,
  "quote_id" uuid,
  "app_user_id" uuid NOT NULL,
  "boxes" integer NOT NULL,
  "expires_at" timestamptz,
  "in_review_since" timestamptz,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_stock_reservation_boxes_positive" CHECK (boxes > 0),
  CONSTRAINT "ck_stock_reservation_status_fields" CHECK (
    (status = 'in_cart' AND cart_id IS NOT NULL AND quote_id IS NULL AND expires_at IS NOT NULL AND in_review_since IS NULL)
    OR (status = 'in_review' AND quote_id IS NOT NULL AND cart_id IS NULL AND expires_at IS NULL AND in_review_since IS NOT NULL))
);

CREATE UNIQUE INDEX "uq_product_line_code" ON "catalog"."product_line" ("code");
CREATE INDEX "idx_product_line_updated_at" ON "catalog"."product_line" ("updated_at");

CREATE UNIQUE INDEX "uq_category_line_name" ON "catalog"."category" ("product_line_id", "name");
CREATE INDEX "idx_category_updated_at" ON "catalog"."category" ("updated_at");
CREATE INDEX "idx_category_name_search" ON "catalog"."category"
  USING gin ("catalog"."search_key"("name") public.gin_trgm_ops);

CREATE UNIQUE INDEX "uq_segment_category_name" ON "catalog"."segment" ("category_id", "name");
CREATE INDEX "idx_segment_updated_at" ON "catalog"."segment" ("updated_at");
CREATE INDEX "idx_segment_name_search" ON "catalog"."segment"
  USING gin ("catalog"."search_key"("name") public.gin_trgm_ops);

CREATE UNIQUE INDEX "uq_partner_code" ON "catalog"."partner" ("code");
CREATE UNIQUE INDEX "uq_partner_name" ON "catalog"."partner" ("name");
CREATE INDEX "idx_partner_product_line_id" ON "catalog"."partner" ("product_line_id");
CREATE INDEX "idx_partner_logo_file_id" ON "catalog"."partner" ("logo_file_id");
CREATE INDEX "idx_partner_updated_at" ON "catalog"."partner" ("updated_at");
CREATE INDEX "idx_partner_name_search" ON "catalog"."partner"
  USING gin ("catalog"."search_key"("name") public.gin_trgm_ops);

CREATE UNIQUE INDEX "uq_brand_partner_name" ON "catalog"."brand" ("partner_id", "name");
CREATE INDEX "idx_brand_updated_at" ON "catalog"."brand" ("updated_at");
CREATE INDEX "idx_brand_name_search" ON "catalog"."brand"
  USING gin ("catalog"."search_key"("name") public.gin_trgm_ops);

CREATE UNIQUE INDEX "uq_product_slug" ON "catalog"."product" ("slug");
CREATE INDEX "idx_product_brand_id" ON "catalog"."product" ("brand_id");
CREATE INDEX "idx_product_segment_id" ON "catalog"."product" ("segment_id");
CREATE INDEX "idx_product_created_by" ON "catalog"."product" ("created_by");
CREATE INDEX "idx_product_updated_by" ON "catalog"."product" ("updated_by");
CREATE INDEX "idx_product_updated_at" ON "catalog"."product" ("updated_at");
CREATE INDEX "idx_product_commercial_name_search" ON "catalog"."product"
  USING gin ("catalog"."search_key"("commercial_name") public.gin_trgm_ops);

CREATE UNIQUE INDEX "uq_presentation_reference" ON "catalog"."presentation" ("reference");
CREATE INDEX "idx_presentation_product_id" ON "catalog"."presentation" ("product_id");
CREATE INDEX "idx_presentation_updated_at" ON "catalog"."presentation" ("updated_at");
CREATE INDEX "idx_presentation_short_name_search" ON "catalog"."presentation"
  USING gin ("catalog"."search_key"("short_name") public.gin_trgm_ops);
CREATE INDEX "idx_presentation_reference_search" ON "catalog"."presentation"
  USING gin ("catalog"."search_key"("reference") public.gin_trgm_ops);

CREATE INDEX "idx_product_image_product_id_sort_order" ON "catalog"."product_image" ("product_id", "sort_order");
CREATE INDEX "idx_product_image_presentation_id" ON "catalog"."product_image" ("presentation_id");
CREATE UNIQUE INDEX "uq_product_image_stored_file_id" ON "catalog"."product_image" ("stored_file_id");
CREATE INDEX "idx_product_image_updated_at" ON "catalog"."product_image" ("updated_at");

CREATE INDEX "idx_stock_reservation_presentation_id" ON "catalog"."stock_reservation" ("presentation_id");
CREATE UNIQUE INDEX "uq_stock_reservation_cart_presentation" ON "catalog"."stock_reservation" ("cart_id", "presentation_id");
CREATE UNIQUE INDEX "uq_stock_reservation_quote_presentation" ON "catalog"."stock_reservation" ("quote_id", "presentation_id");
CREATE INDEX "idx_stock_reservation_app_user_id" ON "catalog"."stock_reservation" ("app_user_id");
CREATE INDEX "idx_stock_reservation_expires_at" ON "catalog"."stock_reservation" ("expires_at") WHERE status = 'in_cart';

COMMENT ON TABLE "catalog"."product_line" IS 'Tabla de catálogo con las tres líneas';
COMMENT ON TABLE "catalog"."partner" IS 'Aliado: empresa cuyos productos distribuye Distrialdana';
COMMENT ON COLUMN "catalog"."product"."commercial_name" IS 'Nombre que ve el cliente. Si falta, se muestra el short_name de la primera presentación (por confirmar, Q-033)';
COMMENT ON COLUMN "catalog"."presentation_stock"."boxes_in_stock" IS 'Cajas en bodega según el ERP, menos lo que ya se descontó por pedidos';
COMMENT ON TABLE "catalog"."stock_reservation" IS 'Solo reservas vigentes (ADR-012). Disponible = stock − reservas vigentes';

ALTER TABLE "catalog"."category" ADD FOREIGN KEY ("product_line_id") REFERENCES "catalog"."product_line" ("product_line_id");
ALTER TABLE "catalog"."segment" ADD FOREIGN KEY ("category_id") REFERENCES "catalog"."category" ("category_id");
ALTER TABLE "catalog"."partner" ADD FOREIGN KEY ("product_line_id") REFERENCES "catalog"."product_line" ("product_line_id");
ALTER TABLE "catalog"."brand" ADD FOREIGN KEY ("partner_id") REFERENCES "catalog"."partner" ("partner_id");
ALTER TABLE "catalog"."product" ADD FOREIGN KEY ("brand_id") REFERENCES "catalog"."brand" ("brand_id");
ALTER TABLE "catalog"."product" ADD FOREIGN KEY ("segment_id") REFERENCES "catalog"."segment" ("segment_id");
ALTER TABLE "catalog"."presentation" ADD FOREIGN KEY ("product_id") REFERENCES "catalog"."product" ("product_id");
ALTER TABLE "catalog"."product_image" ADD FOREIGN KEY ("product_id") REFERENCES "catalog"."product" ("product_id");
ALTER TABLE "catalog"."product_image" ADD FOREIGN KEY ("presentation_id") REFERENCES "catalog"."presentation" ("presentation_id");
ALTER TABLE "catalog"."presentation_stock" ADD FOREIGN KEY ("presentation_id") REFERENCES "catalog"."presentation" ("presentation_id");
ALTER TABLE "catalog"."stock_reservation" ADD FOREIGN KEY ("presentation_id") REFERENCES "catalog"."presentation_stock" ("presentation_id");

-- Las tres líneas del modelo (02-domain/entities-and-rules.md)
INSERT INTO "catalog"."product_line" ("code", "name", "sort_order") VALUES
  ('confectionery', 'Confitería', 1),
  ('food', 'Comida', 2),
  ('cleaning', 'Aseo', 3);
