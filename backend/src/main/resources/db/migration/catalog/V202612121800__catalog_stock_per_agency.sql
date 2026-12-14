-- El stock y las reservas pasan a ser de cada agencia: cada una despacha solo lo que tiene en su bodega
-- (distrialdana-docs, 12-ux-ui/cart.md y ADR-012).
--
-- Todavía no hay stock real en ninguna base: solo datos ficticios de las semillas, que no dicen de qué agencia son. Se
-- borran en vez de inventarles una, y la semilla V202612121801 los vuelve a crear por agencia. Tampoco hay reservas,
-- porque el carrito llega con esta versión.

DELETE FROM catalog.stock_reservation;
DELETE FROM catalog.presentation_stock;

ALTER TABLE catalog.stock_reservation DROP CONSTRAINT stock_reservation_presentation_id_fkey;
DROP INDEX catalog.idx_stock_reservation_presentation_id;

ALTER TABLE catalog.presentation_stock DROP CONSTRAINT presentation_stock_pkey;
ALTER TABLE catalog.presentation_stock
  ADD COLUMN agency_id smallint NOT NULL,
  ADD PRIMARY KEY (presentation_id, agency_id);
CREATE INDEX idx_presentation_stock_agency_id ON catalog.presentation_stock (agency_id);

ALTER TABLE catalog.stock_reservation
  ADD COLUMN agency_id smallint NOT NULL,
  ADD FOREIGN KEY (presentation_id, agency_id) REFERENCES catalog.presentation_stock (presentation_id, agency_id);
CREATE INDEX idx_stock_reservation_presentation_agency ON catalog.stock_reservation (presentation_id, agency_id);

COMMENT ON COLUMN catalog.presentation_stock.agency_id IS 'La bodega donde están las cajas. Sin fila, la presentación está agotada en esa agencia';
COMMENT ON COLUMN catalog.stock_reservation.agency_id IS 'La agencia de la que se apartan las cajas';
