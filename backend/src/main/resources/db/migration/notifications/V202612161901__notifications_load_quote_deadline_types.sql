-- Los avisos de los plazos de las cotizaciones (HU-QUO-013 y HU-QUO-015, 12-ux-ui/quote-deadlines.md#avisos). Los
-- tres del cliente van también por correo (por confirmar). {{expiresAt}} trae "a las 3:20 p. m." o, si es otro día,
-- "el 19 de diciembre a las 9:30 a. m.": termina en "a. m." o "p. m.", así que no va justo antes de un punto.

INSERT INTO notifications.notification_type (code, name, description, source_event, sends_email) VALUES
  ('quote_review_reminder', 'Solicitud sin atender',
   'Una solicitud lleva 15 minutos de horario laboral sin precios', 'QuoteReviewOverdue', false),
  ('quote_review_last_reminder', 'Solicitud a punto de vencer',
   'Una solicitud lleva 1 hora de horario laboral sin precios y se cancela a las 2 horas', 'QuoteReviewOverdue', false),
  ('quote_review_expired', 'Solicitud cancelada por tiempo',
   'La solicitud del cliente se canceló porque pasaron 2 horas sin precios', 'QuoteReviewExpired', true),
  ('quote_review_expired_advisor', 'Solicitud vencida sin precios',
   'Se canceló una solicitud que el asesor había tomado y no alcanzó a cotizar', 'QuoteReviewExpired', false),
  ('quote_offer_reminder', 'Cotización por vencer',
   'Pasó 1 hora de horario laboral sin que el cliente confirmara la cotización', 'QuoteOfferOverdue', true),
  ('quote_offer_expired', 'Cotización vencida',
   'La cotización del cliente se canceló porque pasaron 2 horas sin que la confirmara', 'QuoteOfferExpired', true),
  ('quote_offer_expired_advisor', 'Cotización vencida sin respuesta',
   'Se canceló una cotización del asesor porque el cliente no la confirmó a tiempo', 'QuoteOfferExpired', false);

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, p.channel::notifications.channel_enum, p.subject, p.body
FROM (VALUES
  ('quote_review_reminder', 'in_app', 'Solicitud sin atender',
   '{{quoteNumber}} de {{businessName}} lleva 15 minutos sin atender.'),
  ('quote_review_last_reminder', 'in_app', 'Solicitud a punto de vencer',
   '{{quoteNumber}} de {{businessName}} lleva 1 hora sin atender. Se cancela {{expiresAt}}'),
  ('quote_review_expired', 'in_app', 'Se canceló tu solicitud',
   'Tu solicitud {{quoteNumber}} se canceló porque no alcanzamos a atenderla. Tus cajas quedaron libres.'),
  ('quote_review_expired', 'email', 'Se canceló tu solicitud {{quoteNumber}}',
   E'Hola {{firstName}}:\n\nTu solicitud {{quoteNumber}} se canceló porque no alcanzamos a atenderla a tiempo. Tus cajas quedaron libres y puedes volver a pedirlas desde el catálogo.\n'),
  ('quote_review_expired_advisor', 'in_app', 'Solicitud vencida',
   '{{quoteNumber}} de {{businessName}} se canceló: venció sin precios.'),
  ('quote_offer_reminder', 'in_app', 'Tu cotización está por vencer',
   'Tu cotización {{quoteNumber}} vence {{expiresAt}} Confírmala para no perder las cajas.'),
  ('quote_offer_reminder', 'email', 'Tu cotización {{quoteNumber}} está por vencer',
   E'Hola {{firstName}}:\n\nTu cotización {{quoteNumber}} ya tiene precios y vence {{expiresAt}} Confírmala en Distrialdana para no perder las cajas que tienes apartadas.\n'),
  ('quote_offer_expired', 'in_app', 'Tu cotización venció',
   'Tu cotización {{quoteNumber}} venció y tus cajas quedaron libres.'),
  ('quote_offer_expired', 'email', 'Tu cotización {{quoteNumber}} venció',
   E'Hola {{firstName}}:\n\nTu cotización {{quoteNumber}} venció porque no la confirmaste a tiempo, y tus cajas quedaron libres. Puedes volver a pedirlas desde el catálogo.\n'),
  ('quote_offer_expired_advisor', 'in_app', 'Cotización vencida',
   '{{quoteNumber}} de {{businessName}} venció sin respuesta del cliente.')
) AS p (code, channel, subject, body)
JOIN notifications.notification_type t ON t.code = p.code;
