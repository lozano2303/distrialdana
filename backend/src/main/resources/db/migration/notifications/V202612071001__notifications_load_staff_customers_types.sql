-- Los avisos de Clientes para el personal (Q-054, HU-CUS-002 CA4 y CA7), dentro de la plataforma. El registro nuevo y
-- la verificación rápida les llegan a los asesores y administradores de la agencia (y a los que no tienen agencia); el
-- cliente nuevo, a cartera.

INSERT INTO notifications.notification_type (code, name, description, source_event) VALUES
  ('business_registration_submitted', 'Registro por revisar',  'Un cliente registró su negocio y espera la revisión',     'BusinessRegistrationSubmitted'),
  ('quick_review_requested',          'Verificación rápida',   'Un cliente sin aprobar quiere comprar ya',               'QuickReviewRequested'),
  ('new_customer_sent_to_credit',     'Cliente nuevo para el ERP', 'Un negocio que no está en el ERP pasó a cartera',     'NewCustomerSentToCredit');

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, 'in_app', p.subject, p.body
FROM (VALUES
  ('business_registration_submitted', 'Registro por revisar',
   '{{businessName}} registró su negocio y espera la revisión.'),
  ('quick_review_requested', 'Verificación rápida',
   '{{businessName}} quiere comprar ya: revisa su registro.'),
  ('new_customer_sent_to_credit', 'Cliente nuevo para el ERP',
   '{{businessName}} no está en el ERP: créalo allá, anota el código y apruébalo.')
) AS p (code, subject, body)
JOIN notifications.notification_type t ON t.code = p.code;
