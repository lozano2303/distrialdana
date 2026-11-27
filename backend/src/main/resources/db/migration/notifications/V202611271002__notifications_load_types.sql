-- Los primeros tipos de aviso, todos de Security, con su plantilla dentro de la plataforma.
-- Por ahora ninguno va por correo: eso llega con la cola de correos (v0.2).

INSERT INTO notifications.notification_type (code, name, description, source_event) VALUES
  ('account_locked',   'Cuenta bloqueada',      'La cuenta se bloqueó por intentos fallidos de entrar con contraseña', 'AccountLocked'),
  ('password_changed', 'Contraseña cambiada',   'Se cambió, se recuperó o se puso la contraseña de la cuenta',          'PasswordChanged'),
  ('roles_changed',    'Roles cambiados',       'Un administrador cambió los roles de la cuenta',                       'UserRolesChanged');

INSERT INTO notifications.notification_template (notification_type_id, channel, subject, body)
SELECT t.notification_type_id, 'in_app', p.subject, p.body
FROM (VALUES
  ('account_locked', 'Tu cuenta se bloqueó',
   'Hubo varios intentos fallidos de entrar con tu contraseña, así que tu cuenta quedó bloqueada hasta el {{lockedUntil}}. Si no fuiste tú, cambia tu contraseña cuando se desbloquee.'),
  ('password_changed', 'Tu contraseña cambió',
   'Tu contraseña se cambió el {{changedAt}}. Si no fuiste tú, recupérala de inmediato desde "Olvidé mi contraseña".'),
  ('roles_changed', 'Tus permisos cambiaron',
   '{{changes}} Lo verás completo en unos minutos o al volver a entrar.')
) AS p (code, subject, body)
JOIN notifications.notification_type t ON t.code = p.code;
