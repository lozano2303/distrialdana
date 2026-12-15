-- Tomar la solicitud y poner precios (HU-QUO-003). Desde distrialdana-docs, 06-data/models/07-quotes.dbml.
-- Los plazos (HU-QUO-013 y HU-QUO-015) y el chat agregan sus columnas con sus historias.

ALTER TABLE quotes.quote
  ADD COLUMN advisor_id uuid,
  ADD COLUMN taken_at timestamptz,
  ADD COLUMN priced_at timestamptz,
  ADD COLUMN subtotal_amount numeric(14,2),
  ADD COLUMN tax_amount numeric(14,2),
  ADD COLUMN total_amount numeric(14,2),
  ADD COLUMN tax_rate numeric(5,2),
  ADD CONSTRAINT ck_quote_taken CHECK ((advisor_id IS NULL) = (taken_at IS NULL)),
  ADD CONSTRAINT ck_quote_amounts CHECK (
    (subtotal_amount IS NULL AND tax_amount IS NULL AND total_amount IS NULL)
    OR (subtotal_amount >= 0 AND tax_amount >= 0 AND total_amount = subtotal_amount + tax_amount)),
  ADD CONSTRAINT ck_quote_tax_rate CHECK ((tax_rate IS NULL) = (total_amount IS NULL));

ALTER TABLE quotes.quote_item
  ADD COLUMN price_per_box numeric(14,2),
  ADD COLUMN line_total numeric(14,2),
  ADD CONSTRAINT ck_quote_item_price_not_negative CHECK (price_per_box IS NULL OR price_per_box >= 0),
  ADD CONSTRAINT ck_quote_item_line_total CHECK ((price_per_box IS NULL) = (line_total IS NULL));

CREATE INDEX idx_quote_advisor_status ON quotes.quote (advisor_id, quote_status_id);

COMMENT ON COLUMN quotes.quote.advisor_id IS 'Asesor que la tomó: app_user_id de security. Null = nadie la ha tomado';
COMMENT ON COLUMN quotes.quote.tax_rate IS 'Porcentaje de IVA usado al ponerle precios: si cambia la configuración, las cotizadas no cambian';
COMMENT ON COLUMN quotes.quote_item.price_per_box IS 'Lo pone el asesor, sin IVA. Null mientras está en revisión';
