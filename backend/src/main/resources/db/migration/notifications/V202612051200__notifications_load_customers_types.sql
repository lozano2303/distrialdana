-- Los avisos de Clientes para el cliente (HU-CUS-002 CA9 y CA10), dentro de la plataforma.
-- Los avisos para los revisores de cada agencia esperan la relación entre el personal y su agencia (Q-054).

INSERT INTO notifications.notification_type (code, name, description, source_event) VALUES
  ('business_registration_approved', 'Negocio aprobado',  'El personal aprobó el registro del negocio',              'BusinessRegistrationApproved'),
  ('business_registration_rejected', 'Negocio rechazado', 'El personal rechazó o retiró el registro del negocio',     'BusinessRegistrationRejected');

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, 'in_app', p.subject, p.body
FROM (VALUES
  ('business_registration_approved', 'Ya puedes comprar',
   'Ya revisamos {{businessName}}: desde ahora puedes armar tu carrito y pedir cotizaciones.'),
  ('business_registration_rejected', 'Revisamos tu negocio',
   '{{summary}} Motivo: {{note}}. Si crees que es un error, escríbenos desde Contacto.')
) AS p (code, subject, body)
JOIN notifications.notification_type t ON t.code = p.code;
