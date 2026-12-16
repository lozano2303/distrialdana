-- El aviso al asesor cuando el cliente devuelve al carrito una cotización que él había tomado (HU-QUO-005,
-- 12-ux-ui/quote-adjust.md#avisos). Si nadie la había tomado, no sale.

INSERT INTO notifications.notification_type (code, name, description, source_event, sends_email) VALUES
  ('quote_returned_to_cart', 'Cotización devuelta al carrito',
   'El cliente devolvió a su carrito una cotización que el asesor había tomado, para ajustar las cantidades',
   'QuoteReturnedToCart', false);

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, 'in_app'::notifications.channel_enum, 'Cotización devuelta al carrito',
       '{{quoteNumber}} de {{businessName}} volvió al carrito: el cliente va a ajustar las cantidades.'
FROM notifications.notification_type t
WHERE t.code = 'quote_returned_to_cart';
