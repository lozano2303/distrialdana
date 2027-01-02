-- Módulo merchandising: la configuración y la ruta base (HU-MER-001 y HU-MER-002). Desde distrialdana-docs,
-- 06-data/models/08-merchandising.dbml. Las semanas planeadas, las ausencias y las planillas llegan con sus historias.

CREATE SCHEMA merchandising;

CREATE TYPE merchandising.holiday_policy_enum AS ENUM ('move', 'keep', 'cancel');
CREATE TYPE merchandising.route_item_type_enum AS ENUM ('visit', 'task', 'lunch', 'break');

CREATE TABLE merchandising.merchandising_setting (
  merchandising_setting_id smallint PRIMARY KEY DEFAULT 1,
  cycle_reference_monday date NOT NULL,
  holiday_policy merchandising.holiday_policy_enum NOT NULL DEFAULT 'move',
  stale_erp_data_days smallint NOT NULL DEFAULT 7,
  version integer NOT NULL DEFAULT 0,
  updated_by uuid,
  updated_at timestamptz NOT NULL DEFAULT now(),
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_merchandising_setting_single_row CHECK (merchandising_setting_id = 1),
  CONSTRAINT ck_merchandising_setting_reference_is_monday CHECK (extract(isodow FROM cycle_reference_monday) = 1),
  CONSTRAINT ck_merchandising_setting_stale_days_positive CHECK (stale_erp_data_days > 0)
);

CREATE TABLE merchandising.workday (
  workday_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  merchandiser_user_id uuid,
  day_of_week smallint NOT NULL,
  starts_at time NOT NULL,
  ends_at time NOT NULL,
  target_visit_minutes smallint NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_workday_merchandiser_day UNIQUE NULLS NOT DISTINCT (merchandiser_user_id, day_of_week),
  CONSTRAINT ck_workday_monday_to_saturday CHECK (day_of_week BETWEEN 1 AND 6),
  CONSTRAINT ck_workday_starts_in_the_morning CHECK (starts_at < '12:00'),
  CONSTRAINT ck_workday_ends_after_starts CHECK (ends_at > starts_at),
  CONSTRAINT ck_workday_target_positive CHECK (target_visit_minutes > 0)
);

CREATE TABLE merchandising.base_route (
  base_route_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  merchandiser_user_id uuid NOT NULL,
  version integer NOT NULL DEFAULT 0,
  updated_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_base_route_merchandiser_user_id UNIQUE (merchandiser_user_id)
);

CREATE INDEX idx_base_route_updated_by ON merchandising.base_route (updated_by);

CREATE TABLE merchandising.base_route_item (
  base_route_item_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  base_route_id bigint NOT NULL REFERENCES merchandising.base_route (base_route_id),
  cycle_week smallint NOT NULL,
  day_of_week smallint NOT NULL,
  position smallint NOT NULL,
  item_type merchandising.route_item_type_enum NOT NULL,
  customer_id uuid,
  task_text varchar(100),
  duration_minutes smallint NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_base_route_item_slot UNIQUE (base_route_id, cycle_week, day_of_week, position),
  CONSTRAINT ck_base_route_item_cycle_week CHECK (cycle_week IN (1, 2)),
  CONSTRAINT ck_base_route_item_day CHECK (day_of_week BETWEEN 1 AND 6),
  CONSTRAINT ck_base_route_item_position CHECK (position BETWEEN 1 AND 30),
  CONSTRAINT ck_base_route_item_duration CHECK (duration_minutes BETWEEN 10 AND 300 AND duration_minutes % 10 = 0),
  CONSTRAINT ck_base_route_item_visit_customer CHECK ((item_type = 'visit') = (customer_id IS NOT NULL)),
  CONSTRAINT ck_base_route_item_task_text CHECK ((item_type = 'task') = (task_text IS NOT NULL)),
  CONSTRAINT ck_base_route_item_task_not_blank CHECK (task_text IS NULL OR btrim(task_text) <> '')
);

-- Un solo almuerzo por día
CREATE UNIQUE INDEX uq_base_route_item_lunch ON merchandising.base_route_item (base_route_id, cycle_week, day_of_week)
  WHERE item_type = 'lunch';
-- En qué rutas está un cliente
CREATE INDEX idx_base_route_item_customer_id ON merchandising.base_route_item (customer_id)
  WHERE customer_id IS NOT NULL;

COMMENT ON TABLE merchandising.merchandising_setting IS 'La configuración de mercadeo: una sola fila';
COMMENT ON COLUMN merchandising.merchandising_setting.cycle_reference_monday IS 'Lunes desde el que se cuentan la semana 1 y la semana 2';
COMMENT ON COLUMN merchandising.merchandising_setting.stale_erp_data_days IS 'Avisar si los datos del ERP tienen más de estos días. Se usa desde HU-MER-007';
COMMENT ON COLUMN merchandising.merchandising_setting.version IS 'Bloqueo optimista, también de la jornada por defecto';
COMMENT ON COLUMN merchandising.merchandising_setting.updated_by IS 'app_user_id de security';
COMMENT ON TABLE merchandising.workday IS 'La jornada. Por ahora solo la por defecto, con merchandiser_user_id en null';
COMMENT ON COLUMN merchandising.workday.merchandiser_user_id IS 'app_user_id de security. Null = jornada por defecto para todos';
COMMENT ON COLUMN merchandising.workday.day_of_week IS '1 = lunes … 6 = sábado';
COMMENT ON TABLE merchandising.base_route IS 'Una ruta base por mercaderista. Si la cuenta pierde el rol, se conserva';
COMMENT ON COLUMN merchandising.base_route.merchandiser_user_id IS 'app_user_id de security';
COMMENT ON COLUMN merchandising.base_route.version IS 'Bloqueo optimista: es el ETag de la ruta';
COMMENT ON COLUMN merchandising.base_route.updated_by IS 'app_user_id de security';
COMMENT ON TABLE merchandising.base_route_item IS 'Los bloques de cada día: visitas, tareas, almuerzo y pausas. Guardar la ruta los reemplaza todos';
COMMENT ON COLUMN merchandising.base_route_item.position IS 'Orden del bloque en el día, desde 1 y sin huecos';
COMMENT ON COLUMN merchandising.base_route_item.customer_id IS 'customer_id de customers. Solo en las visitas';
