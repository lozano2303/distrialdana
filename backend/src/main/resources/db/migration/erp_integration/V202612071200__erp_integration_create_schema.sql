-- Módulo erp_integration: importaciones de los reportes del ERP y sus inconsistencias (HU-ERP-001).
-- Generado desde distrialdana-docs, 06-data/models/11-erp-integration.dbml, y ajustado a mano
-- (06-data/migration-strategy.md). Todavía sin sales_record ni erp_inbound_event: llegan con su tajada
-- (ventas en v0.4; los avisos solo si el ERP los tiene).

CREATE SCHEMA "erp_integration";

CREATE TYPE "erp_integration"."report_type_enum" AS ENUM (
  'customers_master',
  'sales',
  'current_routes',
  'products_master',
  'stock'
);

CREATE TYPE "erp_integration"."import_source_enum" AS ENUM (
  'file_upload',
  'api',
  'webhook'
);

CREATE TYPE "erp_integration"."import_status_enum" AS ENUM (
  'received',
  'processing',
  'completed',
  'completed_with_issues',
  'failed',
  'rejected'
);

CREATE TYPE "erp_integration"."issue_severity_enum" AS ENUM (
  'error',
  'warning'
);

CREATE TABLE "erp_integration"."erp_import" (
  "erp_import_id" uuid PRIMARY KEY DEFAULT (uuidv7()),
  "report_type" "erp_integration"."report_type_enum" NOT NULL,
  "source" "erp_integration"."import_source_enum" NOT NULL DEFAULT 'file_upload',
  "status" "erp_integration"."import_status_enum" NOT NULL DEFAULT 'received',
  "cutoff_date" date,
  "stored_file_id" uuid,
  "file_name" varchar(255),
  "file_hash" char(64),
  "uploaded_by" uuid,
  "rows_read" integer NOT NULL DEFAULT 0,
  "rows_loaded" integer NOT NULL DEFAULT 0,
  "rows_with_errors" integer NOT NULL DEFAULT 0,
  "rows_with_warnings" integer NOT NULL DEFAULT 0,
  "failure_reason" varchar(500),
  "started_at" timestamptz,
  "finished_at" timestamptz,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_erp_import_file_required" CHECK (source <> 'file_upload' or stored_file_id is not null),
  CONSTRAINT "ck_erp_import_counts_not_negative" CHECK (rows_read >= 0 and rows_loaded >= 0 and rows_with_errors >= 0 and rows_with_warnings >= 0),
  CONSTRAINT "ck_erp_import_counts_consistent" CHECK (rows_loaded + rows_with_errors <= rows_read),
  CONSTRAINT "ck_erp_import_failure_reason" CHECK (status not in ('failed', 'rejected') or failure_reason is not null),
  CONSTRAINT "ck_erp_import_finished_after_started" CHECK (finished_at is null or started_at is not null)
);

CREATE TABLE "erp_integration"."erp_import_issue" (
  "erp_import_issue_id" bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "erp_import_id" uuid NOT NULL,
  "row_number" integer,
  "severity" "erp_integration"."issue_severity_enum" NOT NULL,
  "field" varchar(60),
  "detail" varchar(500) NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_erp_import_issue_row_positive" CHECK (row_number is null or row_number > 0)
);

CREATE INDEX "idx_erp_import_type_status_cutoff" ON "erp_integration"."erp_import" ("report_type", "status", "cutoff_date");
CREATE INDEX "idx_erp_import_created_at" ON "erp_integration"."erp_import" ("created_at");
CREATE UNIQUE INDEX "uq_erp_import_stored_file_id" ON "erp_integration"."erp_import" ("stored_file_id");
CREATE INDEX "idx_erp_import_type_file_hash" ON "erp_integration"."erp_import" ("report_type", "file_hash");
CREATE INDEX "idx_erp_import_uploaded_by" ON "erp_integration"."erp_import" ("uploaded_by");
-- El worker toma la más vieja en espera
CREATE INDEX "idx_erp_import_waiting" ON "erp_integration"."erp_import" ("created_at") WHERE status in ('received', 'processing');

CREATE INDEX "idx_erp_import_issue_import_severity_row" ON "erp_integration"."erp_import_issue" ("erp_import_id", "severity", "row_number");

ALTER TABLE "erp_integration"."erp_import_issue" ADD FOREIGN KEY ("erp_import_id") REFERENCES "erp_integration"."erp_import" ("erp_import_id");

COMMENT ON TABLE "erp_integration"."erp_import" IS 'Importación de un reporte del ERP: lo importado reemplaza lo anterior en una sola transacción';
COMMENT ON TABLE "erp_integration"."erp_import_issue" IS 'Inconsistencias de una importación, sin copiar los datos de la fila';
