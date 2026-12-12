-- Los avisos de los cambios del negocio con revisión (HU-CUS-005): al personal que los revisa y al cliente.

INSERT INTO notifications.notification_type (code, name, description, source_event) VALUES
  ('business_change_submitted',      'Cambio de negocio por revisar', 'Un cliente pidió cambiar su negocio o agregar una sucursal', 'BusinessChangeSubmitted'),
  ('business_change_sent_to_credit', 'Sucursal por crear en el ERP',  'Una sucursal nueva no está en el ERP y pasó a cartera',     'BusinessChangeSentToCredit'),
  ('business_change_approved',       'Cambio aplicado',               'Se aprobó un cambio del negocio',                           'BusinessChangeApproved'),
  ('business_change_rejected',       'Cambio rechazado',              'Se rechazó un cambio del negocio',                          'BusinessChangeRejected');

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, 'in_app', p.subject, p.body
FROM (VALUES
  ('business_change_submitted', 'Un cliente pidió un cambio',
   '{{businessName}} pidió un cambio de su negocio y espera la revisión.'),
  ('business_change_sent_to_credit', 'Hay una sucursal por crear en el ERP',
   '{{businessName}} agregó una sucursal que no está en el ERP: créala allá, anota el código y apruébala.'),
  ('business_change_approved', 'Aplicamos el cambio de tu negocio',
   '{{summary}}'),
  ('business_change_rejected', 'No pudimos aplicar tu cambio',
   '{{summary}} Motivo: {{note}}. Si crees que es un error, escríbele a tu asesor.')
) AS p (code, subject, body)
JOIN notifications.notification_type t ON t.code = p.code;
