-- Módulo notifications, primera parte (v0.1): tipos, plantillas y los avisos dentro de la plataforma.
-- Generado desde distrialdana-docs, 06-data/models/03-notifications.dbml, y ajustado a mano
-- (06-data/migration-strategy.md). La cola de correos (email_delivery, email_attachment) llega en v0.2.

CREATE SCHEMA "notifications";

CREATE TYPE "notifications"."channel_enum" AS ENUM (
  'in_app',
  'email'
);

CREATE TABLE "notifications"."notification_type" (
  "notification_type_id" smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "code" varchar(50) NOT NULL,
  "name" varchar(80) NOT NULL,
  "description" varchar(200) NOT NULL,
  "source_event" varchar(60),
  "sends_email" boolean NOT NULL DEFAULT false,
  "is_sensitive" boolean NOT NULL DEFAULT false,
  "is_active" boolean NOT NULL DEFAULT true,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "notifications"."notification_template" (
  "notification_template_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "notification_type_id" smallint NOT NULL,
  "channel" "notifications"."channel_enum" NOT NULL,
  "subject" varchar(150),
  "body" text NOT NULL,
  "updated_by" uuid,
  "version" integer NOT NULL DEFAULT 0,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_notification_template_email_subject" CHECK (channel <> 'email' or subject is not null)
);

CREATE TABLE "notifications"."notification" (
  "notification_id" uuid PRIMARY KEY DEFAULT (uuidv7()),
  "notification_type_id" smallint NOT NULL,
  "recipient_app_user_id" uuid NOT NULL,
  "title" varchar(150) NOT NULL,
  "body" text NOT NULL,
  "link_path" varchar(500),
  "source_module" varchar(40),
  "source_entity_id" varchar(40),
  "source_event_id" uuid,
  "read_at" timestamptz,
  "dismissed_at" timestamptz,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_notification_read_after_created" CHECK (read_at is null or read_at >= created_at),
  CONSTRAINT "ck_notification_dismissed_after_created" CHECK (dismissed_at is null or dismissed_at >= created_at)
);

CREATE UNIQUE INDEX "uq_notification_type_code" ON "notifications"."notification_type" ("code");

CREATE UNIQUE INDEX "uq_notification_template_type_channel" ON "notifications"."notification_template" ("notification_type_id", "channel");
CREATE INDEX "idx_notification_template_updated_by" ON "notifications"."notification_template" ("updated_by");

CREATE INDEX "idx_notification_recipient_created_at" ON "notifications"."notification" ("recipient_app_user_id", "created_at");
CREATE INDEX "idx_notification_recipient_unread" ON "notifications"."notification" ("recipient_app_user_id")
  WHERE read_at IS NULL AND dismissed_at IS NULL;
CREATE INDEX "idx_notification_notification_type_id" ON "notifications"."notification" ("notification_type_id");
CREATE UNIQUE INDEX "uq_notification_source_event_recipient_type" ON "notifications"."notification"
  ("source_event_id", "recipient_app_user_id", "notification_type_id");

COMMENT ON TABLE "notifications"."notification_type" IS 'Tabla de catálogo. Decidir qué avisos van por correo es cambiar un dato, no el esquema';
COMMENT ON COLUMN "notifications"."notification_type"."source_event" IS 'Evento de dominio que lo origina, por ejemplo AccountLocked';
COMMENT ON TABLE "notifications"."notification_template" IS 'Una plantilla por tipo y canal. Texto con variables, por ejemplo {{lockedUntil}}. Solo en español';
COMMENT ON TABLE "notifications"."notification" IS 'Avisos dentro de la plataforma. Borrar marca dismissed_at y la purga nocturna lo elimina; así un evento repetido no lo hace reaparecer';
COMMENT ON COLUMN "notifications"."notification"."title" IS 'Ya armado con la plantilla: queda como se vio, aunque la plantilla cambie';
COMMENT ON COLUMN "notifications"."notification"."source_event_id" IS 'Identificador del evento. Evita avisos repetidos';

ALTER TABLE "notifications"."notification_template" ADD FOREIGN KEY ("notification_type_id") REFERENCES "notifications"."notification_type" ("notification_type_id");
ALTER TABLE "notifications"."notification" ADD FOREIGN KEY ("notification_type_id") REFERENCES "notifications"."notification_type" ("notification_type_id");
