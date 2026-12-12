-- Deshabilitar una sucursal que cerró, sin borrarla (HU-CUS-007). Nada de esto lo cambia la importación del ERP.
-- Las tres columnas van juntas; al habilitarla quedan en null y el historial está en la auditoría.

ALTER TABLE customers.business_registration_branch
  ADD COLUMN disabled_at timestamptz,
  ADD COLUMN disabled_by uuid,
  ADD COLUMN disabled_reason varchar(250),
  ADD CONSTRAINT ck_business_registration_branch_disabled
    CHECK ((disabled_at IS NULL) = (disabled_by IS NULL) AND (disabled_at IS NULL) = (disabled_reason IS NULL));

CREATE INDEX idx_business_registration_branch_disabled_by
  ON customers.business_registration_branch (disabled_by);
