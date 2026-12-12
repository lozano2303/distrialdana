-- Los cambios que el cliente pide de su negocio aprobado y que pasan por revisión (HU-CUS-005, 12-ux-ui/my-business.md).
-- El registro y la sucursal no cambian hasta que se aprueba. El teléfono y el correo no pasan por aquí.

CREATE TYPE customers.business_change_type_enum AS ENUM ('main_info', 'branch_update', 'new_branch');

CREATE TYPE customers.business_change_status_enum AS ENUM ('pending', 'new_customer', 'approved', 'rejected', 'cancelled');

CREATE TABLE customers.business_change_request (
  business_change_request_id uuid PRIMARY KEY DEFAULT uuidv7(),
  business_registration_id uuid NOT NULL REFERENCES customers.business_registration (business_registration_id),
  business_registration_branch_id bigint
    REFERENCES customers.business_registration_branch (business_registration_branch_id),
  change_type customers.business_change_type_enum NOT NULL,
  status customers.business_change_status_enum NOT NULL DEFAULT 'pending',
  legal_name varchar(150),
  business_name varchar(150),
  address varchar(200),
  neighborhood varchar(60),
  municipality_id smallint,
  latitude numeric(9,6),
  longitude numeric(9,6),
  sync_erp boolean,
  reviewed_by uuid,
  reviewed_at timestamptz,
  review_note varchar(250),
  version integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_business_change_request_reviewed
    CHECK (status IN ('pending', 'new_customer', 'cancelled') OR reviewed_at IS NOT NULL),
  CONSTRAINT ck_business_change_request_credit_only_new_branch
    CHECK (status <> 'new_customer' OR change_type = 'new_branch'),
  CONSTRAINT ck_business_change_request_main_info
    CHECK ((change_type = 'main_info') = (legal_name IS NOT NULL AND business_name IS NOT NULL)),
  CONSTRAINT ck_business_change_request_branch_data
    CHECK ((change_type = 'main_info') = (address IS NULL AND municipality_id IS NULL)),
  CONSTRAINT ck_business_change_request_branch
    CHECK (change_type <> 'branch_update' OR business_registration_branch_id IS NOT NULL),
  CONSTRAINT ck_business_change_request_coordinates_complete
    CHECK ((latitude IS NULL) = (longitude IS NULL))
);

COMMENT ON TABLE customers.business_change_request IS
  'Cambios que el cliente pide de su negocio aprobado. Nada cambia hasta que se aprueban (HU-CUS-005)';

-- Un solo cambio abierto para la información principal y uno por sucursal; sucursales nuevas puede haber varias
CREATE UNIQUE INDEX uq_business_change_request_main_info_open
  ON customers.business_change_request (business_registration_id)
  WHERE change_type = 'main_info' AND status = 'pending';

CREATE UNIQUE INDEX uq_business_change_request_branch_open
  ON customers.business_change_request (business_registration_branch_id)
  WHERE change_type = 'branch_update' AND status = 'pending';

CREATE INDEX idx_business_change_request_registration_created_at
  ON customers.business_change_request (business_registration_id, created_at);

CREATE INDEX idx_business_change_request_queue ON customers.business_change_request (status, created_at);

CREATE INDEX idx_business_change_request_reviewed_by ON customers.business_change_request (reviewed_by);

-- El revisor decidió no llevar al ERP los datos de la sucursal: la importación no vuelve a pedir el cambio (CA7)
ALTER TABLE customers.business_registration_branch
  ADD COLUMN erp_sync_declined boolean NOT NULL DEFAULT false;
