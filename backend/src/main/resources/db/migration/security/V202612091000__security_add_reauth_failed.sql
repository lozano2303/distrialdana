-- Intentos fallidos al confirmar la contraseña con la sesión abierta bloquearon la cuenta y esa sesión se cerró
-- (HU-SEC-004 CA6).

ALTER TYPE security.session_revoke_reason_enum ADD VALUE 'reauth_failed';
