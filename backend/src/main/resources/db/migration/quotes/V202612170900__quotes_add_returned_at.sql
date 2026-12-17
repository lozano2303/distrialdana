-- Ajustar las cantidades (HU-QUO-005, 12-ux-ui/quote-adjust.md): cuándo el cliente devolvió la cotización a su
-- carrito. Null salvo en returned_to_cart.

ALTER TABLE quotes.quote ADD COLUMN returned_at timestamptz;
