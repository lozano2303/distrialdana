-- Módulo security: schema, enums, 19 tablas, índices, restricciones y comentarios.
-- Generado desde distrialdana-docs, 06-data/models/01-security.dbml, con dbml2sql --postgres,
-- y ajustado a mano (06-data/migration-strategy.md):
--   - identidad "generated always", como piden las convenciones (dbml2sql pone "by default");
--   - llaves foráneas sin DEFERRABLE;
--   - el índice parcial de sesiones activas, anotado en la nota del DBML.

CREATE SCHEMA "security";

CREATE TYPE "security"."user_type_enum" AS ENUM (
  'internal',
  'customer'
);

CREATE TYPE "security"."oauth_provider_enum" AS ENUM (
  'google'
);

CREATE TYPE "security"."verification_purpose_enum" AS ENUM (
  'account_activation',
  'password_reset',
  'email_change'
);

CREATE TYPE "security"."login_failure_reason_enum" AS ENUM (
  'bad_password',
  'unknown_email',
  'account_locked',
  'account_inactive',
  'email_not_verified',
  'ip_limit_reached'
);

CREATE TYPE "security"."session_revoke_reason_enum" AS ENUM (
  'logout',
  'password_change',
  'refresh_token_reuse',
  'admin_action',
  'account_deactivated'
);

CREATE TYPE "security"."legal_document_type_enum" AS ENUM (
  'privacy_policy',
  'data_processing_consent',
  'terms_of_service'
);

CREATE TABLE "security"."app_user" (
  "app_user_id" uuid PRIMARY KEY DEFAULT (uuidv7()),
  "user_status_id" smallint NOT NULL,
  "user_type" security.user_type_enum NOT NULL,
  "email" citext NOT NULL,
  "email_verified_at" timestamptz,
  "last_login_at" timestamptz,
  "version" integer NOT NULL DEFAULT 0,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "security"."user_profile" (
  "app_user_id" uuid PRIMARY KEY,
  "first_name" varchar(80) NOT NULL,
  "last_name" varchar(80) NOT NULL,
  "document_type" varchar(10),
  "document_number" varchar(20),
  "phone" varchar(20),
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_user_profile_document_complete" CHECK ((document_type is null) = (document_number is null))
);

CREATE TABLE "security"."user_status" (
  "user_status_id" SMALLINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "code" varchar(30) NOT NULL,
  "name" varchar(60) NOT NULL,
  "description" varchar(150) NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "security"."user_status_history" (
  "user_status_history_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "app_user_id" uuid NOT NULL,
  "user_status_id" smallint NOT NULL,
  "changed_by" uuid,
  "reason" varchar(150) NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "security"."role" (
  "role_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "code" varchar(30) NOT NULL,
  "name" varchar(60) NOT NULL,
  "description" varchar(150) NOT NULL,
  "user_type" security.user_type_enum NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "security"."permission" (
  "permission_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "code" varchar(50) NOT NULL,
  "name" varchar(80) NOT NULL,
  "module" varchar(40) NOT NULL,
  "description" varchar(150) NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "security"."role_permission" (
  "role_id" bigint NOT NULL,
  "permission_id" bigint NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  PRIMARY KEY ("role_id", "permission_id")
);

CREATE TABLE "security"."user_role" (
  "app_user_id" uuid NOT NULL,
  "role_id" bigint NOT NULL,
  "assigned_by" uuid,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  PRIMARY KEY ("app_user_id", "role_id")
);

CREATE TABLE "security"."login_credentials" (
  "app_user_id" uuid PRIMARY KEY,
  "password_hash" varchar(255) NOT NULL,
  "password_changed_at" timestamptz NOT NULL DEFAULT (now()),
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "security"."password_history" (
  "password_history_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "app_user_id" uuid NOT NULL,
  "password_hash" varchar(255) NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "security"."verification_code" (
  "verification_code_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "app_user_id" uuid NOT NULL,
  "purpose" security.verification_purpose_enum NOT NULL,
  "code_hash" varchar(255) NOT NULL,
  "target_email" citext,
  "attempts" smallint NOT NULL DEFAULT 0,
  "expires_at" timestamptz NOT NULL,
  "used_at" timestamptz,
  "ip_address" inet,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_verification_code_attempts_range" CHECK (attempts between 0 and 5),
  CONSTRAINT "ck_verification_code_expires_after_created" CHECK (expires_at > created_at),
  CONSTRAINT "ck_verification_code_target_email" CHECK ((purpose = 'email_change') = (target_email is not null))
);

CREATE TABLE "security"."auth_session" (
  "auth_session_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "app_user_id" uuid NOT NULL,
  "jti" uuid NOT NULL,
  "ip_address" inet,
  "user_agent" varchar(255),
  "expires_at" timestamptz NOT NULL,
  "revoked_at" timestamptz,
  "revoke_reason" security.session_revoke_reason_enum,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_auth_session_max_duration" CHECK (expires_at <= created_at + interval '30 days'),
  CONSTRAINT "ck_auth_session_revoke_reason" CHECK ((revoked_at is null) = (revoke_reason is null))
);

CREATE TABLE "security"."refresh_token" (
  "refresh_token_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "auth_session_id" bigint NOT NULL,
  "token_hash" varchar(255) NOT NULL,
  "replaced_by_id" bigint,
  "expires_at" timestamptz NOT NULL,
  "revoked_at" timestamptz,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "security"."login_attempt" (
  "login_attempt_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "app_user_id" uuid,
  "email_attempted" citext NOT NULL,
  "is_successful" boolean NOT NULL,
  "failure_reason" security.login_failure_reason_enum,
  "ip_address" inet,
  "user_agent" varchar(255),
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_login_attempt_failure_reason" CHECK (is_successful = (failure_reason is null))
);

CREATE TABLE "security"."account_lockout" (
  "app_user_id" uuid PRIMARY KEY,
  "failed_attempts" smallint NOT NULL DEFAULT 0,
  "window_started_at" timestamptz,
  "locked_until" timestamptz,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_account_lockout_failed_attempts_positive" CHECK (failed_attempts >= 0)
);

CREATE TABLE "security"."oauth_account" (
  "oauth_account_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "app_user_id" uuid NOT NULL,
  "provider" security.oauth_provider_enum NOT NULL,
  "provider_user_id" varchar(100) NOT NULL,
  "email" citext,
  "last_used_at" timestamptz,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "security"."legal_document" (
  "legal_document_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "document_type" security.legal_document_type_enum NOT NULL,
  "version" varchar(20) NOT NULL,
  "title" varchar(150) NOT NULL,
  "content_url" varchar(500) NOT NULL,
  "effective_from" timestamptz NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "security"."policy_acceptance" (
  "policy_acceptance_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "app_user_id" uuid NOT NULL,
  "legal_document_id" bigint NOT NULL,
  "ip_address" inet,
  "user_agent" varchar(255),
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "security"."audit_log" (
  "audit_log_id" BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "app_user_id" uuid,
  "module" varchar(40) NOT NULL,
  "action" varchar(50) NOT NULL,
  "entity_name" varchar(60) NOT NULL,
  "entity_id" varchar(40) NOT NULL,
  "old_values" jsonb,
  "new_values" jsonb,
  "ip_address" inet,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE UNIQUE INDEX "uq_app_user_email" ON "security"."app_user" ("email");

CREATE INDEX "idx_app_user_user_status_id" ON "security"."app_user" ("user_status_id");

CREATE UNIQUE INDEX "uq_user_profile_document" ON "security"."user_profile" ("document_type", "document_number");

CREATE UNIQUE INDEX "uq_user_status_code" ON "security"."user_status" ("code");

CREATE INDEX "idx_user_status_history_app_user_id_created_at" ON "security"."user_status_history" ("app_user_id", "created_at");

CREATE INDEX "idx_user_status_history_user_status_id" ON "security"."user_status_history" ("user_status_id");

CREATE INDEX "idx_user_status_history_changed_by" ON "security"."user_status_history" ("changed_by");

CREATE UNIQUE INDEX "uq_role_code" ON "security"."role" ("code");

CREATE UNIQUE INDEX "uq_permission_code" ON "security"."permission" ("code");

CREATE INDEX "idx_role_permission_permission_id" ON "security"."role_permission" ("permission_id");

CREATE INDEX "idx_user_role_role_id" ON "security"."user_role" ("role_id");

CREATE INDEX "idx_user_role_assigned_by" ON "security"."user_role" ("assigned_by");

CREATE INDEX "idx_password_history_app_user_id_created_at" ON "security"."password_history" ("app_user_id", "created_at");

CREATE INDEX "idx_verification_code_app_user_id_purpose_created_at" ON "security"."verification_code" ("app_user_id", "purpose", "created_at");

CREATE INDEX "idx_verification_code_expires_at" ON "security"."verification_code" ("expires_at");

CREATE UNIQUE INDEX "uq_auth_session_jti" ON "security"."auth_session" ("jti");

-- Índice parcial (DBML no lo expresa): solo las sesiones activas
CREATE INDEX "idx_auth_session_app_user_id_active" ON "security"."auth_session" ("app_user_id") WHERE revoked_at IS NULL;

CREATE INDEX "idx_auth_session_expires_at" ON "security"."auth_session" ("expires_at");

CREATE UNIQUE INDEX "uq_refresh_token_token_hash" ON "security"."refresh_token" ("token_hash");

CREATE UNIQUE INDEX "uq_refresh_token_replaced_by_id" ON "security"."refresh_token" ("replaced_by_id");

CREATE INDEX "idx_refresh_token_auth_session_id" ON "security"."refresh_token" ("auth_session_id");

CREATE INDEX "idx_refresh_token_expires_at" ON "security"."refresh_token" ("expires_at");

CREATE INDEX "idx_login_attempt_app_user_id" ON "security"."login_attempt" ("app_user_id");

CREATE INDEX "idx_login_attempt_email_attempted_created_at" ON "security"."login_attempt" ("email_attempted", "created_at");

CREATE INDEX "idx_login_attempt_ip_address_created_at" ON "security"."login_attempt" ("ip_address", "created_at");

CREATE INDEX "idx_login_attempt_created_at" ON "security"."login_attempt" ("created_at");

CREATE UNIQUE INDEX "uq_oauth_account_provider_user" ON "security"."oauth_account" ("provider", "provider_user_id");

CREATE UNIQUE INDEX "uq_oauth_account_app_user_provider" ON "security"."oauth_account" ("app_user_id", "provider");

CREATE UNIQUE INDEX "uq_legal_document_type_version" ON "security"."legal_document" ("document_type", "version");

CREATE INDEX "idx_legal_document_type_effective_from" ON "security"."legal_document" ("document_type", "effective_from");

CREATE UNIQUE INDEX "uq_policy_acceptance_app_user_document" ON "security"."policy_acceptance" ("app_user_id", "legal_document_id");

CREATE INDEX "idx_policy_acceptance_legal_document_id" ON "security"."policy_acceptance" ("legal_document_id");

CREATE INDEX "idx_audit_log_entity" ON "security"."audit_log" ("entity_name", "entity_id");

CREATE INDEX "idx_audit_log_app_user_id_created_at" ON "security"."audit_log" ("app_user_id", "created_at");

CREATE INDEX "idx_audit_log_created_at" ON "security"."audit_log" ("created_at");

COMMENT ON TABLE "security"."app_user" IS 'Se llama app_user porque "user" es palabra reservada en PostgreSQL. No se borra: se desactiva con su estado';

COMMENT ON COLUMN "security"."app_user"."app_user_id" IS 'UUID v7, nativo en PostgreSQL 18. Es el identificador que ven la API y los demás módulos';

COMMENT ON COLUMN "security"."app_user"."email_verified_at" IS 'Null = correo sin verificar. La PQRSF y la postulación lo exigen';

COMMENT ON COLUMN "security"."app_user"."version" IS 'Bloqueo optimista (@Version de JPA)';

COMMENT ON TABLE "security"."user_profile" IS 'Datos personales (Ley 1581). Solo se guardan después de aceptar la política';

COMMENT ON COLUMN "security"."user_profile"."document_type" IS 'CC, CE, NIT, PP';

COMMENT ON TABLE "security"."user_status" IS 'Tabla de catálogo: estado de negocio con historial';

COMMENT ON COLUMN "security"."user_status"."code" IS 'pending_activation, active, suspended, locked, inactive';

COMMENT ON COLUMN "security"."user_status"."name" IS 'Nombre en español para mostrar';

COMMENT ON TABLE "security"."user_status_history" IS 'Evidencia: nunca se borra';

COMMENT ON COLUMN "security"."user_status_history"."changed_by" IS 'Null = el sistema';

COMMENT ON COLUMN "security"."user_status_history"."created_at" IS 'Cuándo cambió el estado';

COMMENT ON TABLE "security"."role" IS 'Roles iniciales: admin, sales_advisor, billing, merchandiser, treasury, human_resources, customer.
Por confirmar si son roles o permisos: coordinador de mercadeo, aprobador de órdenes de compra
y quien elabora órdenes. Cualquiera de las dos opciones es una fila de datos,
así que la decisión no cambia el esquema.
';

COMMENT ON COLUMN "security"."role"."user_type" IS 'A qué tipo de usuario se puede asignar';

COMMENT ON COLUMN "security"."permission"."code" IS 'modulo.accion, por ejemplo purchase_order.approve';

COMMENT ON COLUMN "security"."permission"."module" IS 'Módulo dueño: catalog, quotes, purchasing...';

COMMENT ON TABLE "security"."user_role" IS 'Asignar o quitar un rol queda en audit_log';

COMMENT ON COLUMN "security"."user_role"."assigned_by" IS 'Null = el sistema';

COMMENT ON COLUMN "security"."user_role"."created_at" IS 'Cuándo se asignó';

COMMENT ON TABLE "security"."login_credentials" IS 'Opcional: quien entra solo con Google no tiene fila aquí';

COMMENT ON COLUMN "security"."login_credentials"."password_hash" IS 'Formato {argon2}… del DelegatingPasswordEncoder';

COMMENT ON TABLE "security"."password_history" IS 'No se pueden reutilizar las últimas 5 contraseñas. Se conservan solo las 5 más recientes por usuario';

COMMENT ON COLUMN "security"."password_history"."created_at" IS 'Cuándo se dejó de usar';

COMMENT ON TABLE "security"."verification_code" IS 'Al emitir un código nuevo se invalidan los anteriores del mismo propósito';

COMMENT ON COLUMN "security"."verification_code"."code_hash" IS 'Código de 6 dígitos, solo su hash';

COMMENT ON COLUMN "security"."verification_code"."target_email" IS 'Solo para email_change: el correo nuevo que se verifica';

COMMENT ON COLUMN "security"."verification_code"."attempts" IS 'Intentos fallidos; al llegar a 5 el código deja de servir';

COMMENT ON COLUMN "security"."verification_code"."expires_at" IS '15 minutos después de crearse';

COMMENT ON COLUMN "security"."verification_code"."used_at" IS 'Sirve una sola vez';

COMMENT ON COLUMN "security"."auth_session"."jti" IS 'Identificador del JWT, nunca el token';

COMMENT ON COLUMN "security"."auth_session"."expires_at" IS 'Máximo 30 días desde que se crea; después hay que iniciar sesión otra vez';

COMMENT ON COLUMN "security"."auth_session"."created_at" IS 'Cuándo empezó la sesión';

COMMENT ON TABLE "security"."refresh_token" IS 'Si llega un token que ya tiene replaced_by_id, se revoca la sesión completa con refresh_token_reuse';

COMMENT ON COLUMN "security"."refresh_token"."replaced_by_id" IS 'El token que lo reemplazó al usarse (rotación)';

COMMENT ON COLUMN "security"."refresh_token"."expires_at" IS '7 días después de crearse, sin pasar el vencimiento de la sesión';

COMMENT ON COLUMN "security"."login_attempt"."app_user_id" IS 'Null si el correo no existe';

COMMENT ON COLUMN "security"."login_attempt"."created_at" IS 'Cuándo fue el intento';

COMMENT ON COLUMN "security"."account_lockout"."failed_attempts" IS '5 fallos en 15 minutos bloquean la cuenta';

COMMENT ON COLUMN "security"."account_lockout"."window_started_at" IS 'Inicio de la ventana de 15 minutos';

COMMENT ON COLUMN "security"."account_lockout"."locked_until" IS '15 minutos después del quinto fallo. Un administrador puede desbloquear antes';

COMMENT ON COLUMN "security"."oauth_account"."provider_user_id" IS 'Identificador de la persona en Google';

COMMENT ON COLUMN "security"."oauth_account"."email" IS 'Correo que reportó Google al vincular';

COMMENT ON COLUMN "security"."oauth_account"."created_at" IS 'Cuándo se vinculó';

COMMENT ON TABLE "security"."legal_document" IS 'La versión vigente de cada tipo es la de mayor effective_from que ya empezó.
Las versiones no se editan: cada cambio es una versión nueva.
Si una versión nueva obliga a aceptar otra vez (por confirmar).
';

COMMENT ON COLUMN "security"."legal_document"."version" IS 'Por ejemplo 1.0';

COMMENT ON COLUMN "security"."legal_document"."content_url" IS 'Página o PDF publicado de esa versión';

COMMENT ON TABLE "security"."policy_acceptance" IS 'Evidencia de la autorización (RNF-PRI-02): quién aceptó qué versión, cuándo y desde dónde. Nunca se borra';

COMMENT ON COLUMN "security"."policy_acceptance"."created_at" IS 'Cuándo aceptó';

COMMENT ON TABLE "security"."audit_log" IS 'RNF-AUD-01. Los demás módulos registran aquí por la interfaz pública de security. Nunca se borra';

COMMENT ON COLUMN "security"."audit_log"."app_user_id" IS 'Quién lo hizo. Null = el sistema';

COMMENT ON COLUMN "security"."audit_log"."module" IS 'Módulo donde pasó: catalog, purchasing, security...';

COMMENT ON COLUMN "security"."audit_log"."action" IS 'Por ejemplo product.price_update o user_role.assign';

COMMENT ON COLUMN "security"."audit_log"."entity_id" IS 'Identificador del registro como texto (uuid o número)';

COMMENT ON COLUMN "security"."audit_log"."old_values" IS 'Sin contraseñas, tokens ni códigos';

COMMENT ON COLUMN "security"."audit_log"."new_values" IS 'Sin contraseñas, tokens ni códigos';

ALTER TABLE "security"."app_user" ADD FOREIGN KEY ("user_status_id") REFERENCES "security"."user_status" ("user_status_id");

ALTER TABLE "security"."user_profile" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."user_status_history" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."user_status_history" ADD FOREIGN KEY ("user_status_id") REFERENCES "security"."user_status" ("user_status_id");

ALTER TABLE "security"."user_status_history" ADD FOREIGN KEY ("changed_by") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."role_permission" ADD FOREIGN KEY ("role_id") REFERENCES "security"."role" ("role_id");

ALTER TABLE "security"."role_permission" ADD FOREIGN KEY ("permission_id") REFERENCES "security"."permission" ("permission_id");

ALTER TABLE "security"."user_role" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."user_role" ADD FOREIGN KEY ("role_id") REFERENCES "security"."role" ("role_id");

ALTER TABLE "security"."user_role" ADD FOREIGN KEY ("assigned_by") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."login_credentials" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."password_history" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."verification_code" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."auth_session" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."refresh_token" ADD FOREIGN KEY ("auth_session_id") REFERENCES "security"."auth_session" ("auth_session_id");

ALTER TABLE "security"."refresh_token" ADD FOREIGN KEY ("replaced_by_id") REFERENCES "security"."refresh_token" ("refresh_token_id");

ALTER TABLE "security"."login_attempt" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."account_lockout" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."oauth_account" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."policy_acceptance" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");

ALTER TABLE "security"."policy_acceptance" ADD FOREIGN KEY ("legal_document_id") REFERENCES "security"."legal_document" ("legal_document_id");

ALTER TABLE "security"."audit_log" ADD FOREIGN KEY ("app_user_id") REFERENCES "security"."app_user" ("app_user_id");
