-- Los avisos del pago aprobado (HU-QUO-004, 12-ux-ui/quote-confirm.md#avisos): uno al asesor y otro al cliente.

INSERT INTO notifications.notification_type (code, name, description, source_event) VALUES
  ('order_paid', 'Pedido pagado', 'El cliente pagó en línea un pedido de una cotización del asesor', 'OrderPaid'),
  ('order_payment_received', 'Pago recibido', 'La pasarela aprobó el pago del pedido del cliente', 'OrderPaid');

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT notification_type_id, 'in_app', 'Pedido pagado', '{{businessName}} pagó el pedido {{orderNumber}}.'
FROM notifications.notification_type WHERE code = 'order_paid';

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT notification_type_id, 'in_app', 'Pago recibido', 'Recibimos tu pago del pedido {{orderNumber}}.'
FROM notifications.notification_type WHERE code = 'order_payment_received';
