-- El nombre de la agencia no se repite sin importar mayúsculas, como ya revisa AgencyAdminService con IgnoreCase
-- (hallazgo B-02 de la revisión técnica, 2026-12-02). Con el índice anterior, dos peticiones a la vez pasaban las dos.

DROP INDEX "locations"."uq_agency_name";
CREATE UNIQUE INDEX "uq_agency_name" ON "locations"."agency" (lower("name"));
