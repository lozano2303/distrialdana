-- Los avisos de tomar y poner precios (HU-QUO-003, 12-ux-ui/quote-pricing.md#avisos).

INSERT INTO notifications.notification_type (code, name, description, source_event) VALUES
  ('quote_priced', 'Cotización con precios', 'El asesor le puso precios a la cotización del cliente', 'QuotePriced'),
  ('quote_cancelled', 'Cotización cancelada por el cliente', 'El cliente canceló una cotización que el asesor había tomado', 'QuoteCancelled');

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT notification_type_id, 'in_app', 'Tu cotización tiene precios',
  'Tu cotización {{quoteNumber}} ya tiene precios: {{total}}.'
FROM notifications.notification_type WHERE code = 'quote_priced';

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT notification_type_id, 'in_app', 'El cliente canceló la cotización',
  '{{businessName}} canceló la cotización {{quoteNumber}}.'
FROM notifications.notification_type WHERE code = 'quote_cancelled';
