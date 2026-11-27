-- Módulo storage: datos de los archivos, sus versiones y el registro de cambios. El contenido vive en RustFS.
-- Generado desde distrialdana-docs, 06-data/models/02-storage.dbml, y ajustado a mano
-- (06-data/migration-strategy.md):
--   - identidad "generated always", como piden las convenciones;
--   - la llave foránea circular de la versión vigente, agregada al final;
--   - los índices parciales de huérfanos y de contenido por borrar.

CREATE SCHEMA "storage";

CREATE TYPE "storage"."file_change_action_enum" AS ENUM (
  'created',
  'replaced',
  'removed',
  'content_purged'
);

CREATE TABLE "storage"."file_category" (
  "file_category_id" smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "code" varchar(40) NOT NULL,
  "name" varchar(60) NOT NULL,
  "owner_module" varchar(40) NOT NULL,
  "is_public" boolean NOT NULL DEFAULT false,
  "max_size_bytes" bigint,
  "purge_after_upload_days" smallint,
  "purge_after_replaced_days" smallint,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_file_category_max_size_positive" CHECK (max_size_bytes is null or max_size_bytes > 0),
  CONSTRAINT "ck_file_category_purge_after_upload_positive" CHECK (purge_after_upload_days is null or purge_after_upload_days > 0),
  CONSTRAINT "ck_file_category_purge_after_replaced_positive" CHECK (purge_after_replaced_days is null or purge_after_replaced_days > 0)
);

CREATE TABLE "storage"."file_category_media_type" (
  "file_category_id" smallint NOT NULL,
  "media_type" varchar(100) NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  PRIMARY KEY ("file_category_id", "media_type")
);

CREATE TABLE "storage"."stored_file" (
  "stored_file_id" uuid PRIMARY KEY DEFAULT (uuidv7()),
  "file_category_id" smallint NOT NULL,
  "current_version_id" bigint,
  "original_name" varchar(255) NOT NULL,
  "created_by" uuid,
  "attached_at" timestamptz,
  "removed_at" timestamptz,
  "removed_by" uuid,
  "version" integer NOT NULL DEFAULT 0,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_stored_file_removed_by" CHECK (removed_by is null or removed_at is not null)
);

CREATE TABLE "storage"."file_version" (
  "file_version_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "stored_file_id" uuid NOT NULL,
  "version_number" integer NOT NULL,
  "bucket" varchar(63) NOT NULL,
  "object_key" varchar(500) NOT NULL,
  "media_type" varchar(100) NOT NULL,
  "size_bytes" bigint NOT NULL,
  "content_hash" char(64) NOT NULL,
  "uploaded_by" uuid,
  "replaced_at" timestamptz,
  "purge_content_after" timestamptz,
  "content_purged_at" timestamptz,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_file_version_number_positive" CHECK (version_number > 0),
  CONSTRAINT "ck_file_version_size_positive" CHECK (size_bytes > 0),
  CONSTRAINT "ck_file_version_content_hash_format" CHECK (content_hash ~ '^[0-9a-f]{64}$'),
  CONSTRAINT "ck_file_version_replaced_after_created" CHECK (replaced_at is null or replaced_at >= created_at)
);

CREATE TABLE "storage"."file_change_log" (
  "file_change_log_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "stored_file_id" uuid NOT NULL,
  "file_version_id" bigint,
  "action" "storage"."file_change_action_enum" NOT NULL,
  "changed_by" uuid,
  "ip_address" inet,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_file_change_log_version_by_action" CHECK ((action = 'removed') = (file_version_id is null))
);

CREATE UNIQUE INDEX "uq_file_category_code" ON "storage"."file_category" ("code");

CREATE INDEX "idx_stored_file_file_category_id" ON "storage"."stored_file" ("file_category_id");
CREATE UNIQUE INDEX "uq_stored_file_current_version_id" ON "storage"."stored_file" ("current_version_id");
CREATE INDEX "idx_stored_file_created_by" ON "storage"."stored_file" ("created_by");
CREATE INDEX "idx_stored_file_removed_by" ON "storage"."stored_file" ("removed_by");
CREATE INDEX "idx_stored_file_unattached" ON "storage"."stored_file" ("created_at") WHERE attached_at IS NULL;

CREATE UNIQUE INDEX "uq_file_version_stored_file_number" ON "storage"."file_version" ("stored_file_id", "version_number");
CREATE UNIQUE INDEX "uq_file_version_bucket_object_key" ON "storage"."file_version" ("bucket", "object_key");
CREATE INDEX "idx_file_version_uploaded_by" ON "storage"."file_version" ("uploaded_by");
CREATE INDEX "idx_file_version_purge_pending" ON "storage"."file_version" ("purge_content_after") WHERE content_purged_at IS NULL;

CREATE INDEX "idx_file_change_log_stored_file_id_created_at" ON "storage"."file_change_log" ("stored_file_id", "created_at");
CREATE INDEX "idx_file_change_log_file_version_id" ON "storage"."file_change_log" ("file_version_id");
CREATE INDEX "idx_file_change_log_created_at" ON "storage"."file_change_log" ("created_at");

COMMENT ON TABLE "storage"."file_category" IS 'Tabla de catálogo. Ambos plazos en null = el contenido no se borra (PDF de órdenes aprobadas)';
COMMENT ON COLUMN "storage"."file_category"."is_public" IS 'true solo para las imágenes del catálogo: se ven sin sesión y van al bucket público (RNF-PRI-04)';
COMMENT ON COLUMN "storage"."file_category"."max_size_bytes" IS 'Tamaño máximo (TD-013)';
COMMENT ON TABLE "storage"."stored_file" IS 'Se llama stored_file para no chocar con nombres genéricos como "file" en el código';
COMMENT ON COLUMN "storage"."stored_file"."current_version_id" IS 'Versión vigente. Null solo mientras se sube la primera';
COMMENT ON COLUMN "storage"."stored_file"."original_name" IS 'Nombre con el que se subió; solo para mostrar, nunca para armar rutas';
COMMENT ON COLUMN "storage"."stored_file"."attached_at" IS 'Cuándo el módulo dueño confirmó que lo usa. Null pasadas 24 horas = huérfano';
COMMENT ON COLUMN "storage"."stored_file"."version" IS 'Bloqueo optimista: evita que dos personas reemplacen a la vez';
COMMENT ON TABLE "storage"."file_version" IS 'Una versión no se edita: reemplazar el archivo crea otra. Evento FileVersionCreated';
COMMENT ON COLUMN "storage"."file_version"."object_key" IS 'Llave del objeto. La genera la plataforma; incluye la huella para que la CDN la guarde sin vencimiento';
COMMENT ON COLUMN "storage"."file_version"."media_type" IS 'Tipo real, detectado por el contenido y no por la extensión';
COMMENT ON COLUMN "storage"."file_version"."content_hash" IS 'SHA-256 del contenido, en hexadecimal';
COMMENT ON TABLE "storage"."file_change_log" IS 'RNF-AUD-02. Nunca se borra';

ALTER TABLE "storage"."file_category_media_type" ADD FOREIGN KEY ("file_category_id") REFERENCES "storage"."file_category" ("file_category_id");
ALTER TABLE "storage"."stored_file" ADD FOREIGN KEY ("file_category_id") REFERENCES "storage"."file_category" ("file_category_id");
ALTER TABLE "storage"."file_version" ADD FOREIGN KEY ("stored_file_id") REFERENCES "storage"."stored_file" ("stored_file_id");
ALTER TABLE "storage"."stored_file" ADD FOREIGN KEY ("current_version_id") REFERENCES "storage"."file_version" ("file_version_id");
ALTER TABLE "storage"."file_change_log" ADD FOREIGN KEY ("stored_file_id") REFERENCES "storage"."stored_file" ("stored_file_id");
ALTER TABLE "storage"."file_change_log" ADD FOREIGN KEY ("file_version_id") REFERENCES "storage"."file_version" ("file_version_id");
