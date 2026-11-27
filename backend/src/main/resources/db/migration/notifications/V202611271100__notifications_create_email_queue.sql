-- Módulo notifications, segunda parte (v0.2): la cola de correos.
-- Generado desde distrialdana-docs, 06-data/models/03-notifications.dbml, y ajustado a mano
-- (06-data/migration-strategy.md). email_attachment llega con las órdenes de compra, que son las que la usan.

CREATE TYPE "notifications"."email_status_enum" AS ENUM (
  'pending',
  'sending',
  'sent',
  'failed',
  'cancelled'
);

CREATE TABLE "notifications"."email_delivery" (
  "email_delivery_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "notification_type_id" smallint NOT NULL,
  "notification_id" uuid,
  "recipient_app_user_id" uuid,
  "recipient_email" citext NOT NULL,
  "subject" varchar(200) NOT NULL,
  "body" text,
  "status" "notifications"."email_status_enum" NOT NULL DEFAULT 'pending',
  "attempts" smallint NOT NULL DEFAULT 0,
  "next_attempt_at" timestamptz,
  "last_error" varchar(500),
  "provider_message_id" varchar(200),
  "sent_at" timestamptz,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_email_delivery_attempts_positive" CHECK (attempts >= 0),
  CONSTRAINT "ck_email_delivery_sent_at" CHECK ((status = 'sent') = (sent_at is not null))
);

CREATE INDEX "idx_email_delivery_pending" ON "notifications"."email_delivery" ("next_attempt_at")
  WHERE status = 'pending';
CREATE INDEX "idx_email_delivery_notification_id" ON "notifications"."email_delivery" ("notification_id");
CREATE INDEX "idx_email_delivery_notification_type_id" ON "notifications"."email_delivery" ("notification_type_id");
CREATE INDEX "idx_email_delivery_recipient_app_user_id" ON "notifications"."email_delivery" ("recipient_app_user_id");
CREATE INDEX "idx_email_delivery_created_at" ON "notifications"."email_delivery" ("created_at");
-- Para rescatar los que quedaron a medio enviar si el worker se cayó
CREATE INDEX "idx_email_delivery_sending" ON "notifications"."email_delivery" ("updated_at")
  WHERE status = 'sending';

COMMENT ON TABLE "notifications"."email_delivery" IS 'Cola de correos: el worker los envía con reintentos. Cada uno queda armado, con la dirección que tenía la persona al encolarlo';
COMMENT ON COLUMN "notifications"."email_delivery"."body" IS 'Ya armado. Null cuando el tipo es sensible';
COMMENT ON COLUMN "notifications"."email_delivery"."next_attempt_at" IS 'Cuándo intentarlo otra vez; cada reintento espera más que el anterior';
COMMENT ON COLUMN "notifications"."email_delivery"."last_error" IS 'Último error del proveedor, sin datos personales';

ALTER TABLE "notifications"."email_delivery" ADD FOREIGN KEY ("notification_type_id") REFERENCES "notifications"."notification_type" ("notification_type_id");
-- Si la purga borra el aviso (por ejemplo, porque su dueño lo borró), el correo se queda sin él
ALTER TABLE "notifications"."email_delivery" ADD FOREIGN KEY ("notification_id") REFERENCES "notifications"."notification" ("notification_id")
  ON DELETE SET NULL;
