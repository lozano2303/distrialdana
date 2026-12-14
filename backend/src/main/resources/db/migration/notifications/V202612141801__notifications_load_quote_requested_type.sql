-- El aviso a los asesores de la agencia cuando un cliente envía su carrito (HU-QUO-002).

INSERT INTO notifications.notification_type (code, name, description, source_event) VALUES
  ('quote_requested', 'Solicitud de cotización', 'Un cliente envió su carrito para cotizar', 'QuoteRequested');

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT notification_type_id, 'in_app', 'Hay una solicitud nueva',
  'Hay una solicitud nueva: {{quoteNumber}} de {{businessName}}, {{boxes}}.'
FROM notifications.notification_type WHERE code = 'quote_requested';
