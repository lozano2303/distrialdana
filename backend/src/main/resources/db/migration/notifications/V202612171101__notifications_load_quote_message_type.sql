-- El aviso de un mensaje del chat que lleva 1 minuto sin leer, uno por conversación (HU-QUO-008,
-- 12-ux-ui/quote-chat.md#avisos). Solo en la campana y sin el texto del mensaje.

INSERT INTO notifications.notification_type (code, name, description, source_event, sends_email) VALUES
  ('quote_message_received', 'Mensaje en una cotización',
   'La otra persona escribió en el chat de la cotización y el mensaje lleva 1 minuto sin leer',
   'QuoteMessagesUnread', false);

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, 'in_app'::notifications.channel_enum, 'Mensaje en una cotización',
       '{{sender}} te escribió en {{quoteNumber}}.'
FROM notifications.notification_type t
WHERE t.code = 'quote_message_received';
