-- Módulo locations: departamentos y municipios del DANE, agencias y los municipios que atiende cada una.
-- Generado desde distrialdana-docs, 06-data/models/04-locations.dbml, y ajustado a mano
-- (06-data/migration-strategy.md):
--   - identidad "generated always", como piden las convenciones;
--   - el índice para buscar municipios con o sin tildes (HU-LOC-001 CA2);
--   - el índice único parcial de la sede principal.
-- Las agencias no se cargan aquí: sus nombres son datos de la empresa y los crea el administrador por la API.

CREATE SCHEMA "locations";

-- unaccent() no es IMMUTABLE porque depende de su diccionario; fijándolo, sirve para un índice.
CREATE FUNCTION "locations"."search_key"(value text) RETURNS text
  LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
  RETURN lower(public.unaccent('public.unaccent'::regdictionary, value));

COMMENT ON FUNCTION "locations"."search_key"(text) IS 'Texto en minúsculas y sin tildes, para buscar municipios';

CREATE TABLE "locations"."department" (
  "department_id" smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "dane_code" char(2) NOT NULL,
  "name" varchar(60) NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_department_dane_code_format" CHECK (dane_code ~ '^[0-9]{2}$')
);

CREATE TABLE "locations"."municipality" (
  "municipality_id" smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "department_id" smallint NOT NULL,
  "dane_code" char(5) NOT NULL,
  "name" varchar(80) NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_municipality_dane_code_format" CHECK (dane_code ~ '^[0-9]{5}$')
);

CREATE TABLE "locations"."agency" (
  "agency_id" smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  "name" varchar(80) NOT NULL,
  "municipality_id" smallint NOT NULL,
  "is_headquarters" boolean NOT NULL DEFAULT false,
  "is_active" boolean NOT NULL DEFAULT true,
  "updated_by" uuid,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "locations"."agency_coverage" (
  "agency_id" smallint NOT NULL,
  "municipality_id" smallint NOT NULL,
  "updated_by" uuid,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  PRIMARY KEY ("agency_id", "municipality_id")
);

CREATE UNIQUE INDEX "uq_department_dane_code" ON "locations"."department" ("dane_code");
CREATE UNIQUE INDEX "uq_department_name" ON "locations"."department" ("name");

CREATE UNIQUE INDEX "uq_municipality_dane_code" ON "locations"."municipality" ("dane_code");
CREATE INDEX "idx_municipality_department_id_name" ON "locations"."municipality" ("department_id", "name");
CREATE INDEX "idx_municipality_name" ON "locations"."municipality"
  USING gin ("locations"."search_key"("name") public.gin_trgm_ops);

CREATE UNIQUE INDEX "uq_agency_name" ON "locations"."agency" ("name");
CREATE INDEX "idx_agency_municipality_id" ON "locations"."agency" ("municipality_id");
CREATE UNIQUE INDEX "uq_agency_headquarters" ON "locations"."agency" ("is_headquarters") WHERE is_headquarters;
CREATE INDEX "idx_agency_updated_by" ON "locations"."agency" ("updated_by");

CREATE UNIQUE INDEX "uq_agency_coverage_municipality_id" ON "locations"."agency_coverage" ("municipality_id");
CREATE INDEX "idx_agency_coverage_updated_by" ON "locations"."agency_coverage" ("updated_by");

COMMENT ON TABLE "locations"."department" IS 'Tabla de catálogo. Se carga con una migración de datos';
COMMENT ON COLUMN "locations"."department"."dane_code" IS 'Código DANE del departamento';
COMMENT ON TABLE "locations"."municipality" IS 'Tabla de catálogo: todo el país, de la DIVIPOLA';
COMMENT ON COLUMN "locations"."municipality"."dane_code" IS 'Código DANE del municipio: los 2 primeros dígitos son los del departamento';
COMMENT ON COLUMN "locations"."agency"."municipality_id" IS 'Dónde queda la agencia';
COMMENT ON COLUMN "locations"."agency"."is_headquarters" IS 'true = sede principal';
COMMENT ON COLUMN "locations"."agency"."updated_by" IS 'app_user_id de security';
COMMENT ON TABLE "locations"."agency_coverage" IS 'Municipios que atiende cada agencia. Un municipio sin fila aquí está fuera de cobertura';
COMMENT ON COLUMN "locations"."agency_coverage"."updated_by" IS 'app_user_id de security';

ALTER TABLE "locations"."municipality" ADD FOREIGN KEY ("department_id") REFERENCES "locations"."department" ("department_id");
ALTER TABLE "locations"."agency" ADD FOREIGN KEY ("municipality_id") REFERENCES "locations"."municipality" ("municipality_id");
ALTER TABLE "locations"."agency_coverage" ADD FOREIGN KEY ("agency_id") REFERENCES "locations"."agency" ("agency_id");
ALTER TABLE "locations"."agency_coverage" ADD FOREIGN KEY ("municipality_id") REFERENCES "locations"."municipality" ("municipality_id");
