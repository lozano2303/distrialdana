-- El aviso al cliente cuando el asesor cancela su cotización (HU-QUO-014, 12-ux-ui/quote-advisor-cancel.md#avisos). Dice
-- lo mismo con los dos motivos: al cliente no se le cuenta que parecía una orden falsa.

INSERT INTO notifications.notification_type (code, name, description, source_event, sends_email) VALUES
  ('quote_cancelled_by_advisor', 'Cotización cancelada por el asesor',
   'El asesor canceló la cotización del cliente porque no recibió respuesta en el chat', 'QuoteCancelled', true);

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, p.channel::notifications.channel_enum, p.subject, p.body
FROM (VALUES
  ('in_app', 'Se canceló tu cotización',
   'Tu asesor canceló la cotización {{quoteNumber}} porque no recibió respuesta. Tus cajas quedaron libres.'),
  ('email', 'Se canceló tu cotización {{quoteNumber}}',
   E'Hola {{firstName}}:\n\nTu asesor canceló la cotización {{quoteNumber}} porque no recibió respuesta. Tus cajas quedaron libres y puedes volver a pedirlas desde el catálogo.\n')
) AS p (channel, subject, body)
CROSS JOIN notifications.notification_type t
WHERE t.code = 'quote_cancelled_by_advisor';
