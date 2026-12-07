-- El personal de cada agencia (Q-054, decidido el 2026-12-07): a quién le llegan los avisos de los clientes de la
-- agencia. El rol sigue en security; aquí solo queda la agencia, una por persona.

CREATE TABLE "locations"."agency_staff" (
  "app_user_id" uuid PRIMARY KEY,
  "agency_id" smallint NOT NULL,
  "updated_by" uuid,
  "created_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE INDEX "idx_agency_staff_agency_id" ON "locations"."agency_staff" ("agency_id");
CREATE INDEX "idx_agency_staff_updated_by" ON "locations"."agency_staff" ("updated_by");

COMMENT ON TABLE "locations"."agency_staff" IS 'El personal de cada agencia. Quien no tiene fila recibe los avisos de todas';
COMMENT ON COLUMN "locations"."agency_staff"."app_user_id" IS 'Cuenta interna: app_user_id de security, sin llave foránea. Una sola agencia por persona';
COMMENT ON COLUMN "locations"."agency_staff"."updated_by" IS 'app_user_id de security';

ALTER TABLE "locations"."agency_staff" ADD FOREIGN KEY ("agency_id") REFERENCES "locations"."agency" ("agency_id");
