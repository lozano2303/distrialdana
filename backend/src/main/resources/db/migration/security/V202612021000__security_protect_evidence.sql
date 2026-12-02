-- La evidencia nunca se borra ni se cambia: audit_log, user_status_history y policy_acceptance solo aceptan INSERT
-- (hallazgo D-01 de la revisión técnica, 2026-12-02). Los privilegios por defecto le dan UPDATE y DELETE al usuario de
-- la aplicación sobre todas las tablas; estos triggers lo impiden sin importar el usuario. Son por sentencia, así que
-- también frenan un UPDATE o DELETE que no toque filas, y TRUNCATE.
-- Solo el dueño de las tablas (el usuario de migraciones) podría apagarlos, y eso pasaría por una migración revisada.

CREATE FUNCTION security.reject_evidence_change() RETURNS trigger
  LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'La tabla %.% es evidencia: no se puede cambiar ni borrar (%)', TG_TABLE_SCHEMA, TG_TABLE_NAME, TG_OP
    USING ERRCODE = 'insufficient_privilege';
END;
$$;

CREATE TRIGGER "trg_audit_log_append_only" BEFORE UPDATE OR DELETE OR TRUNCATE ON "security"."audit_log"
  FOR EACH STATEMENT EXECUTE FUNCTION security.reject_evidence_change();

CREATE TRIGGER "trg_user_status_history_append_only"
  BEFORE UPDATE OR DELETE OR TRUNCATE ON "security"."user_status_history"
  FOR EACH STATEMENT EXECUTE FUNCTION security.reject_evidence_change();

CREATE TRIGGER "trg_policy_acceptance_append_only"
  BEFORE UPDATE OR DELETE OR TRUNCATE ON "security"."policy_acceptance"
  FOR EACH STATEMENT EXECUTE FUNCTION security.reject_evidence_change();

COMMENT ON FUNCTION security.reject_evidence_change() IS 'Rechaza UPDATE, DELETE y TRUNCATE en las tablas de evidencia (D-01)';
