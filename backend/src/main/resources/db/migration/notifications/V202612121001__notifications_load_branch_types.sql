-- Los avisos al cliente cuando un administrador deshabilita o habilita una de sus sucursales (HU-CUS-007).

INSERT INTO notifications.notification_type (code, name, description, source_event) VALUES
  ('business_branch_disabled', 'Sucursal deshabilitada', 'Un administrador deshabilitó una sucursal del negocio',       'BusinessBranchDisabled'),
  ('business_branch_enabled',  'Sucursal habilitada',    'Un administrador volvió a habilitar una sucursal del negocio', 'BusinessBranchEnabled');

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, 'in_app', p.subject, p.body
FROM (VALUES
  ('business_branch_disabled', 'Deshabilitamos una de tus sucursales',
   'Ya no puedes pedir desde {{address}}. Motivo: {{reason}}. Si crees que es un error, escríbele a tu asesor.'),
  ('business_branch_enabled', 'Tu sucursal está habilitada otra vez',
   'Habilitamos {{address}}: ya puedes pedir desde ella.')
) AS p (code, subject, body)
JOIN notifications.notification_type t ON t.code = p.code;
