-- Se cerró una sesión porque alguien falló la contraseña al intentar cerrar las otras (HU-SEC-004 CA6). Distinto
-- del de cuenta bloqueada al entrar, y también por correo. La hora termina en "a. m." o "p. m.", así que no va
-- justo antes de un punto.

INSERT INTO notifications.notification_type (code, name, description, source_event, sends_email) VALUES
  ('session_closed_reauth_failed', 'Sesión cerrada por intentos fallidos',
   'Se cerró una sesión porque falló varias veces la contraseña al intentar cerrar las demás',
   'SessionClosedAfterFailedReauth', true);

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, p.channel::notifications.channel_enum, p.subject, p.body
FROM (VALUES
  ('in_app', 'Cerramos una sesión que tal vez no era tuya',
   'Desde {{device}} escribieron mal tu contraseña varias veces al intentar cerrar tus otras sesiones. Cerramos esa sesión y, hasta el {{lockedUntil}}, tu cuenta queda bloqueada. Si no fuiste tú, cambia tu contraseña.'),
  ('email', 'Cerramos una sesión que tal vez no era tuya',
   E'Hola {{firstName}}:\n\nDesde {{device}} escribieron mal tu contraseña varias veces al intentar cerrar tus otras sesiones en Distrialdana. Cerramos esa sesión y, hasta el {{lockedUntil}}, tu cuenta queda bloqueada.\n\nSi fuiste tú, vuelve a entrar cuando se desbloquee. Si no, cambia tu contraseña y revisa tus sesiones abiertas.\n')
) AS p (channel, subject, body)
JOIN notifications.notification_type t ON t.code = 'session_closed_reauth_failed';
