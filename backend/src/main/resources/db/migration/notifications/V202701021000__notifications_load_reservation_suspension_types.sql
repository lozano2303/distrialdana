-- Los avisos de la suspensión de reservas (HU-CUS-003, 12-ux-ui/reservation-suspension.md#avisos): a los
-- administradores cuando la plataforma suspende un negocio, y al cliente cuando se la levantan. Al cliente no se le avisa
-- al suspenderlo ni se le dice el motivo.

INSERT INTO notifications.notification_type (code, name, description, source_event, sends_email) VALUES
  ('customer_reservations_suspended', 'Reservas suspendidas',
   'La plataforma suspendió las reservas de un negocio por posibles órdenes falsas', 'CustomerReservationsSuspended', true),
  ('customer_reservations_restored', 'Reservas restablecidas',
   'Un administrador levantó la suspensión y el cliente ya puede pedir', 'CustomerReservationsRestored', true);

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, p.channel::notifications.channel_enum, p.subject, p.body
FROM (VALUES
  ('customer_reservations_suspended', 'in_app', 'Reservas suspendidas',
   'Suspendimos las reservas de {{businessName}}: {{count}} cancelaciones por posible orden falsa en {{days}} días. Revisa el caso.'),
  ('customer_reservations_suspended', 'email', 'Reservas suspendidas: {{businessName}}',
   E'Hola {{firstName}}:\n\nSuspendimos las reservas de {{businessName}}: {{count}} cancelaciones por posible orden falsa en {{days}} días. No puede apartar cajas hasta que un administrador revise el caso en su ficha y levante la suspensión.\n'),
  ('customer_reservations_restored', 'in_app', 'Ya puedes volver a pedir',
   'Ya puedes volver a apartar cajas y pedir cotizaciones.'),
  ('customer_reservations_restored', 'email', 'Ya puedes volver a pedir',
   E'Hola {{firstName}}:\n\nYa puedes volver a apartar cajas y pedir cotizaciones desde el catálogo.\n')
) AS p (code, channel, subject, body)
JOIN notifications.notification_type t ON t.code = p.code;
