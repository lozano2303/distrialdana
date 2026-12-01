-- Los triggers de catalog.product.search_text solo recalculan si cambia algo que entra en el texto. Con UPDATE OF se
-- disparaban cuando la columna estaba en el SET aunque el valor fuera el mismo: una sincronización del ERP que mande
-- todas las columnas de cada presentación reescribía cada producto y su índice GIN (revisión de rendimiento del
-- catálogo, 2026-12-01, PERF-001).

DROP TRIGGER "trg_presentation_search_text" ON "catalog"."presentation";

CREATE TRIGGER "trg_presentation_search_text_insert_delete" AFTER INSERT OR DELETE ON "catalog"."presentation"
  FOR EACH ROW EXECUTE FUNCTION catalog.product_refresh_search_text();

CREATE TRIGGER "trg_presentation_search_text_update"
  AFTER UPDATE OF "product_id", "short_name", "reference", "is_active" ON "catalog"."presentation"
  FOR EACH ROW
  WHEN ((OLD.product_id, OLD.short_name, OLD.reference, OLD.is_active)
        IS DISTINCT FROM (NEW.product_id, NEW.short_name, NEW.reference, NEW.is_active))
  EXECUTE FUNCTION catalog.product_refresh_search_text();

DROP TRIGGER "trg_product_search_text" ON "catalog"."product";

CREATE TRIGGER "trg_product_search_text_insert" BEFORE INSERT ON "catalog"."product"
  FOR EACH ROW EXECUTE FUNCTION catalog.product_set_search_text();

CREATE TRIGGER "trg_product_search_text_update"
  BEFORE UPDATE OF "commercial_name", "brand_id", "segment_id" ON "catalog"."product"
  FOR EACH ROW
  WHEN ((OLD.commercial_name, OLD.brand_id, OLD.segment_id)
        IS DISTINCT FROM (NEW.commercial_name, NEW.brand_id, NEW.segment_id))
  EXECUTE FUNCTION catalog.product_set_search_text();
