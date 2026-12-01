-- El texto en que se busca cada producto (HU-CAT-003), guardado en vez de calcularlo en cada búsqueda
-- (distrialdana-docs, 11-quality/performance-testing.md#primera-medición-catálogo): el nombre comercial, la marca,
-- el aliado, la categoría, el segmento y el nombre corto y la referencia de las presentaciones activas, sin tildes ni
-- mayúsculas. Lo mantienen los triggers de abajo, así sale bien escriba quien escriba: el panel, el ERP o una semilla.

-- El texto de un producto con estos datos. Cuenta las presentaciones activas que ya están en la tabla.
CREATE FUNCTION "catalog"."product_search_text"(product_id uuid, commercial_name text, brand_id bigint, segment_id bigint)
  RETURNS text
  LANGUAGE sql STABLE PARALLEL SAFE
  RETURN catalog.search_key(concat_ws(' ', commercial_name,
    (SELECT concat_ws(' ', b.name, pa.name) FROM catalog.brand b
     JOIN catalog.partner pa ON pa.partner_id = b.partner_id WHERE b.brand_id = product_search_text.brand_id),
    (SELECT concat_ws(' ', c.name, s.name) FROM catalog.segment s
     JOIN catalog.category c ON c.category_id = s.category_id WHERE s.segment_id = product_search_text.segment_id),
    (SELECT string_agg(pr.short_name || ' ' || pr.reference, ' ') FROM catalog.presentation pr
     WHERE pr.product_id = product_search_text.product_id AND pr.is_active)));

COMMENT ON FUNCTION "catalog"."product_search_text"(uuid, text, bigint, bigint) IS
  'El texto en que se busca un producto: lo guarda product.search_text';

ALTER TABLE "catalog"."product" ADD COLUMN "search_text" text;

UPDATE "catalog"."product" p
SET search_text = catalog.product_search_text(p.product_id, p.commercial_name, p.brand_id, p.segment_id);

ALTER TABLE "catalog"."product" ALTER COLUMN "search_text" SET DEFAULT '';
ALTER TABLE "catalog"."product" ALTER COLUMN "search_text" SET NOT NULL;

COMMENT ON COLUMN "catalog"."product"."search_text" IS
  'Texto de búsqueda sin tildes ni mayúsculas; lo mantienen los triggers, nunca la aplicación';

-- Cada palabra se busca con LIKE '%palabra%': el índice trigram sirve desde tres letras
CREATE INDEX "idx_product_search_text" ON "catalog"."product" USING gin ("search_text" public.gin_trgm_ops);

-- El producto mismo: al crearlo o cambiarle el nombre, la marca o el segmento
CREATE FUNCTION "catalog"."product_set_search_text"() RETURNS trigger
  LANGUAGE plpgsql AS $$
BEGIN
  NEW.search_text := catalog.product_search_text(NEW.product_id, NEW.commercial_name, NEW.brand_id, NEW.segment_id);
  RETURN NEW;
END $$;

CREATE TRIGGER "trg_product_search_text" BEFORE INSERT OR UPDATE OF "commercial_name", "brand_id", "segment_id"
  ON "catalog"."product" FOR EACH ROW EXECUTE FUNCTION catalog.product_set_search_text();

-- Lo que el producto toma de otras tablas: se recalculan solo los productos afectados
CREATE FUNCTION "catalog"."product_refresh_search_text"() RETURNS trigger
  LANGUAGE plpgsql AS $$
BEGIN
  IF TG_TABLE_NAME = 'presentation' THEN
    UPDATE catalog.product p
    SET search_text = catalog.product_search_text(p.product_id, p.commercial_name, p.brand_id, p.segment_id)
    WHERE p.product_id IN (NEW.product_id, OLD.product_id);
  ELSIF TG_TABLE_NAME = 'brand' THEN
    UPDATE catalog.product p
    SET search_text = catalog.product_search_text(p.product_id, p.commercial_name, p.brand_id, p.segment_id)
    WHERE p.brand_id = NEW.brand_id;
  ELSIF TG_TABLE_NAME = 'partner' THEN
    UPDATE catalog.product p
    SET search_text = catalog.product_search_text(p.product_id, p.commercial_name, p.brand_id, p.segment_id)
    FROM catalog.brand b WHERE b.brand_id = p.brand_id AND b.partner_id = NEW.partner_id;
  ELSIF TG_TABLE_NAME = 'segment' THEN
    UPDATE catalog.product p
    SET search_text = catalog.product_search_text(p.product_id, p.commercial_name, p.brand_id, p.segment_id)
    WHERE p.segment_id = NEW.segment_id;
  ELSIF TG_TABLE_NAME = 'category' THEN
    UPDATE catalog.product p
    SET search_text = catalog.product_search_text(p.product_id, p.commercial_name, p.brand_id, p.segment_id)
    FROM catalog.segment s WHERE s.segment_id = p.segment_id AND s.category_id = NEW.category_id;
  END IF;
  RETURN NULL;
END $$;

CREATE TRIGGER "trg_presentation_search_text"
  AFTER INSERT OR DELETE OR UPDATE OF "product_id", "short_name", "reference", "is_active"
  ON "catalog"."presentation" FOR EACH ROW EXECUTE FUNCTION catalog.product_refresh_search_text();

CREATE TRIGGER "trg_brand_search_text" AFTER UPDATE OF "name" ON "catalog"."brand"
  FOR EACH ROW WHEN (OLD.name IS DISTINCT FROM NEW.name) EXECUTE FUNCTION catalog.product_refresh_search_text();

CREATE TRIGGER "trg_partner_search_text" AFTER UPDATE OF "name" ON "catalog"."partner"
  FOR EACH ROW WHEN (OLD.name IS DISTINCT FROM NEW.name) EXECUTE FUNCTION catalog.product_refresh_search_text();

CREATE TRIGGER "trg_segment_search_text" AFTER UPDATE OF "name" ON "catalog"."segment"
  FOR EACH ROW WHEN (OLD.name IS DISTINCT FROM NEW.name) EXECUTE FUNCTION catalog.product_refresh_search_text();

CREATE TRIGGER "trg_category_search_text" AFTER UPDATE OF "name" ON "catalog"."category"
  FOR EACH ROW WHEN (OLD.name IS DISTINCT FROM NEW.name) EXECUTE FUNCTION catalog.product_refresh_search_text();
