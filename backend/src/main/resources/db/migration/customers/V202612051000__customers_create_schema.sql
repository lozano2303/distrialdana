-- Módulo customers: clientes del ERP, registro del negocio, cambios para el ERP, incidencias y suspensiones.
-- Generado desde distrialdana-docs, 06-data/models/06-customers.dbml, y ajustado a mano
-- (06-data/migration-strategy.md):
--   - identidad "generated always", como piden las convenciones;
--   - los índices únicos parciales (un registro abierto por cuenta, una cuenta aprobada por documento,
--     una suspensión activa por cliente) y el índice de nombres sin tildes;
--   - el documento se compara normalizado: solo letras y números, en minúsculas.
-- Sin datos: los clientes llegan del ERP y los registros los crean los clientes (Q-017).

CREATE SCHEMA "customers";

-- El documento sin puntos, guiones ni espacios: "900.111.222-3" y "9001112223" son el mismo.
CREATE FUNCTION "customers"."document_key"(value text) RETURNS text
  LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
  RETURN lower(regexp_replace(value, '[^0-9A-Za-z]', '', 'g'));

COMMENT ON FUNCTION "customers"."document_key"(text) IS 'NIT o cédula normalizado, para comparar documentos';

-- unaccent() no es IMMUTABLE porque depende de su diccionario; fijándolo, sirve para un índice.
CREATE FUNCTION "customers"."search_key"(value text) RETURNS text
  LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
  RETURN lower(public.unaccent('public.unaccent'::regdictionary, value));

COMMENT ON FUNCTION "customers"."search_key"(text) IS 'Texto en minúsculas y sin tildes, para buscar clientes por nombre';

CREATE TYPE "customers"."registration_status_enum" AS ENUM ('pending', 'new_customer', 'approved', 'rejected', 'revoked');

CREATE TYPE "customers"."erp_change_type_enum" AS ENUM ('new_customer', 'data_update');

CREATE TYPE "customers"."incident_type_enum" AS ENUM ('delivery_rejection', 'false_order');

CREATE TABLE "customers"."sales_channel" (
  "sales_channel_id" smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "code" varchar(30) NOT NULL,
  "name" varchar(60) NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "customers"."customer" (
  "customer_id" uuid PRIMARY KEY DEFAULT (uuidv7()),
  "erp_code" varchar(30) NOT NULL,
  "business_name" varchar(150) NOT NULL,
  "tax_id" varchar(20),
  "email" varchar(254),
  "phone" varchar(30),
  "agency_id" smallint NOT NULL,
  "municipality_id" smallint,
  "zone" varchar(60),
  "address" varchar(200),
  "latitude" numeric(9,6),
  "longitude" numeric(9,6),
  "sales_channel_id" smallint,
  "is_active" boolean NOT NULL DEFAULT true,
  "deactivated_at" timestamptz,
  "synced_at" timestamptz,
  "version" integer NOT NULL DEFAULT 0,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_customer_coordinates_complete" CHECK ((latitude is null) = (longitude is null)),
  CONSTRAINT "ck_customer_latitude_range" CHECK (latitude is null or latitude between -90 and 90),
  CONSTRAINT "ck_customer_longitude_range" CHECK (longitude is null or longitude between -180 and 180),
  CONSTRAINT "ck_customer_deactivated_at" CHECK (is_active or deactivated_at is not null)
);

CREATE TABLE "customers"."business_registration" (
  "business_registration_id" uuid PRIMARY KEY DEFAULT (uuidv7()),
  "app_user_id" uuid NOT NULL,
  "document_type" varchar(30) NOT NULL,
  "tax_id" varchar(20) NOT NULL,
  "legal_name" varchar(150) NOT NULL,
  "business_name" varchar(150) NOT NULL,
  "phone" varchar(30) NOT NULL,
  "email" varchar(254) NOT NULL,
  "status" "customers"."registration_status_enum" NOT NULL DEFAULT 'pending',
  "quick_review_requested_at" timestamptz,
  "reviewed_by" uuid,
  "reviewed_at" timestamptz,
  "review_note" varchar(250),
  "version" integer NOT NULL DEFAULT 0,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_business_registration_reviewed" CHECK (status in ('pending', 'new_customer') or reviewed_at is not null)
);

CREATE TABLE "customers"."business_registration_branch" (
  "business_registration_branch_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "business_registration_id" uuid NOT NULL,
  "address" varchar(200) NOT NULL,
  "neighborhood" varchar(60),
  "municipality_id" smallint NOT NULL,
  "latitude" numeric(9,6),
  "longitude" numeric(9,6),
  "customer_id" uuid,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_business_registration_branch_coordinates_complete" CHECK ((latitude is null) = (longitude is null)),
  CONSTRAINT "ck_business_registration_branch_latitude_range" CHECK (latitude is null or latitude between -90 and 90),
  CONSTRAINT "ck_business_registration_branch_longitude_range" CHECK (longitude is null or longitude between -180 and 180)
);

CREATE TABLE "customers"."erp_change" (
  "erp_change_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "customer_id" uuid NOT NULL,
  "change_type" "customers"."erp_change_type_enum" NOT NULL,
  "changes" jsonb NOT NULL,
  "business_registration_id" uuid,
  "exported_at" timestamptz,
  "exported_by" uuid,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_erp_change_exported" CHECK ((exported_at is null) = (exported_by is null))
);

CREATE TABLE "customers"."customer_incident" (
  "customer_incident_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "customer_id" uuid NOT NULL,
  "incident_type" "customers"."incident_type_enum" NOT NULL,
  "source_module" varchar(40) NOT NULL,
  "source_id" uuid NOT NULL,
  "source_event_id" uuid NOT NULL,
  "reason" varchar(250),
  "created_by" uuid,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "customers"."customer_reservation_suspension" (
  "customer_reservation_suspension_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "customer_id" uuid NOT NULL,
  "reason" varchar(250) NOT NULL,
  "suspended_by" uuid,
  "lifted_at" timestamptz,
  "lifted_by" uuid,
  "lift_note" varchar(250),
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_customer_reservation_suspension_lifted" CHECK ((lifted_at is null) = (lifted_by is null)),
  CONSTRAINT "ck_customer_reservation_suspension_lifted_after" CHECK (lifted_at is null or lifted_at >= created_at)
);

CREATE UNIQUE INDEX "uq_sales_channel_code" ON "customers"."sales_channel" ("code");

CREATE UNIQUE INDEX "uq_customer_erp_code" ON "customers"."customer" ("erp_code");
CREATE INDEX "idx_customer_tax_id" ON "customers"."customer" ("customers"."document_key"("tax_id"));
CREATE INDEX "idx_customer_agency_id" ON "customers"."customer" ("agency_id");
CREATE INDEX "idx_customer_municipality_id" ON "customers"."customer" ("municipality_id");
CREATE INDEX "idx_customer_sales_channel_id" ON "customers"."customer" ("sales_channel_id");
CREATE INDEX "idx_customer_business_name" ON "customers"."customer"
  USING gin ("customers"."search_key"("business_name") public.gin_trgm_ops);

CREATE UNIQUE INDEX "uq_business_registration_app_user_open" ON "customers"."business_registration" ("app_user_id")
  WHERE status IN ('pending', 'new_customer', 'approved');
CREATE UNIQUE INDEX "uq_business_registration_tax_id_approved" ON "customers"."business_registration"
  ("customers"."document_key"("tax_id")) WHERE status = 'approved';
CREATE INDEX "idx_business_registration_queue" ON "customers"."business_registration"
  ("status", "quick_review_requested_at", "created_at");
CREATE INDEX "idx_business_registration_reviewed_by" ON "customers"."business_registration" ("reviewed_by");

CREATE INDEX "idx_business_registration_branch_registration_id" ON "customers"."business_registration_branch" ("business_registration_id");
CREATE INDEX "idx_business_registration_branch_customer_id" ON "customers"."business_registration_branch" ("customer_id");
CREATE INDEX "idx_business_registration_branch_municipality_id" ON "customers"."business_registration_branch" ("municipality_id");

CREATE INDEX "idx_erp_change_pending" ON "customers"."erp_change" ("exported_at", "created_at");
CREATE INDEX "idx_erp_change_customer_id" ON "customers"."erp_change" ("customer_id");
CREATE INDEX "idx_erp_change_business_registration_id" ON "customers"."erp_change" ("business_registration_id");
CREATE INDEX "idx_erp_change_exported_by" ON "customers"."erp_change" ("exported_by");

CREATE INDEX "idx_customer_incident_customer_type_created_at" ON "customers"."customer_incident"
  ("customer_id", "incident_type", "created_at");
CREATE UNIQUE INDEX "uq_customer_incident_source_event_id" ON "customers"."customer_incident" ("source_event_id");
CREATE INDEX "idx_customer_incident_created_by" ON "customers"."customer_incident" ("created_by");

CREATE UNIQUE INDEX "uq_customer_reservation_suspension_active" ON "customers"."customer_reservation_suspension"
  ("customer_id") WHERE lifted_at IS NULL;
CREATE INDEX "idx_customer_reservation_suspension_customer_created_at" ON "customers"."customer_reservation_suspension"
  ("customer_id", "created_at");
CREATE INDEX "idx_customer_reservation_suspension_suspended_by" ON "customers"."customer_reservation_suspension" ("suspended_by");
CREATE INDEX "idx_customer_reservation_suspension_lifted_by" ON "customers"."customer_reservation_suspension" ("lifted_by");

COMMENT ON TABLE "customers"."customer" IS 'Clientes del ERP. Los datos del registro aprobado mandan en contacto y ubicación hasta que el ERP se actualice';
COMMENT ON TABLE "customers"."business_registration" IS 'El cliente registra su negocio desde cero y nunca ve datos del ERP (Q-017)';
COMMENT ON TABLE "customers"."business_registration_branch" IS 'Sucursales del registro; al aprobar, cada una queda unida a un cliente del ERP';
COMMENT ON TABLE "customers"."erp_change" IS 'Clientes nuevos y datos que cambiaron, para cargar en el ERP';
COMMENT ON COLUMN "customers"."customer"."tax_id" IS 'NIT o cédula. Dato personal si es persona natural';
COMMENT ON COLUMN "customers"."business_registration"."tax_id" IS 'Documento como lo escribió el cliente. Dato personal si es persona natural';

ALTER TABLE "customers"."customer" ADD FOREIGN KEY ("sales_channel_id") REFERENCES "customers"."sales_channel" ("sales_channel_id");
ALTER TABLE "customers"."business_registration_branch" ADD FOREIGN KEY ("business_registration_id") REFERENCES "customers"."business_registration" ("business_registration_id");
ALTER TABLE "customers"."business_registration_branch" ADD FOREIGN KEY ("customer_id") REFERENCES "customers"."customer" ("customer_id");
ALTER TABLE "customers"."erp_change" ADD FOREIGN KEY ("customer_id") REFERENCES "customers"."customer" ("customer_id");
ALTER TABLE "customers"."erp_change" ADD FOREIGN KEY ("business_registration_id") REFERENCES "customers"."business_registration" ("business_registration_id");
ALTER TABLE "customers"."customer_incident" ADD FOREIGN KEY ("customer_id") REFERENCES "customers"."customer" ("customer_id");
ALTER TABLE "customers"."customer_reservation_suspension" ADD FOREIGN KEY ("customer_id") REFERENCES "customers"."customer" ("customer_id");
