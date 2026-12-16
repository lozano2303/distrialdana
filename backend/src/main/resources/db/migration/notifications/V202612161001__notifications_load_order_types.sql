-- Los avisos de confirmar el pedido (HU-QUO-004, 12-ux-ui/quote-confirm.md#avisos). Los del pago llegan con su entrega.

INSERT INTO notifications.notification_type (code, name, description, source_event) VALUES
  ('order_placed', 'Pedido confirmado', 'El cliente confirmó como pedido una cotización del asesor', 'OrderPlaced'),
  ('order_delivery_confirmed', 'Dirección de entrega confirmada', 'El asesor confirmó la otra dirección de entrega del pedido', 'OrderDeliveryConfirmed');

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT notification_type_id, 'in_app', 'Pedido confirmado',
  '{{businessName}} confirmó el pedido {{orderNumber}} por {{total}}, {{payment}}.'
FROM notifications.notification_type WHERE code = 'order_placed';

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT notification_type_id, 'in_app', 'Dirección de entrega confirmada',
  '{{advisorName}} confirmó la dirección de entrega de tu pedido {{orderNumber}}.'
FROM notifications.notification_type WHERE code = 'order_delivery_confirmed';
