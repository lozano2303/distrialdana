-- Los avisos de Security que también van por correo (HU-NOT-001 CA2), con su plantilla de correo.
-- El correo de "tu contraseña cambió" deja de enviarlo Security por su cuenta: ahora sale de esta cola.
-- Las plantillas reciben las mismas variables del aviso, más {{firstName}}.

UPDATE notifications.notification_type SET sends_email = true, updated_at = now()
WHERE code IN ('account_locked', 'password_changed');

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, 'email', p.subject, p.body
FROM (VALUES
  ('account_locked', 'Tu cuenta se bloqueó',
   E'Hola {{firstName}}:\n\nHubo varios intentos fallidos de entrar con tu contraseña, así que tu cuenta en Distrialdana quedó bloqueada hasta el {{lockedUntil}}.\n\nSi no fuiste tú, cambia tu contraseña cuando se desbloquee.\n'),
  ('password_changed', 'Tu contraseña cambió',
   E'Hola {{firstName}}:\n\nLa contraseña de tu cuenta en Distrialdana cambió el {{changedAt}} y se cerraron tus otras sesiones.\nSi no fuiste tú, recupera tu contraseña de inmediato con "¿Olvidaste tu contraseña?".\n')
) AS p (code, subject, body)
JOIN notifications.notification_type t ON t.code = p.code;
