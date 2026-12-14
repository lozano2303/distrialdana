-- Las cotizaciones (HU-QUO-002, 006 y 007). Desde distrialdana-docs, 06-data/models/07-quotes.dbml.
-- Los plazos, los precios y el chat agregan sus columnas y tablas con sus historias.

CREATE TYPE quotes.quote_cancel_reason_enum AS ENUM
  ('customer_request', 'customer_inactive', 'possible_false_order', 'review_expired', 'customer_no_response');
CREATE TYPE quotes.customer_cancel_motive_enum AS ENUM ('wrong_order', 'not_needed', 'slow_response', 'other');

CREATE TABLE quotes.quote_status (
  quote_status_id smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  code varchar(30) NOT NULL,
  name varchar(60) NOT NULL,
  is_final boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_quote_status_code UNIQUE (code)
);

INSERT INTO quotes.quote_status (code, name, is_final) VALUES
  ('in_review', 'En revisión', false),
  ('priced', 'Cotizada', false),
  ('ordered', 'Pedido', true),
  ('cancelled', 'Cancelada', true),
  ('returned_to_cart', 'Devuelta al carrito', true);

CREATE TABLE quotes.quote (
  quote_id uuid PRIMARY KEY DEFAULT uuidv7(),
  quote_number varchar(20) NOT NULL,
  quote_status_id smallint NOT NULL REFERENCES quotes.quote_status (quote_status_id),
  customer_id uuid NOT NULL,
  requested_by uuid NOT NULL,
  agency_id smallint NOT NULL,
  requested_at timestamptz NOT NULL DEFAULT now(),
  cancel_reason quotes.quote_cancel_reason_enum,
  customer_cancel_motive quotes.customer_cancel_motive_enum,
  cancelled_by uuid,
  cancelled_at timestamptz,
  version integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_quote_quote_number UNIQUE (quote_number),
  CONSTRAINT ck_quote_number_format CHECK (quote_number ~ '^COT-[0-9]{4}-[0-9]{6}$'),
  CONSTRAINT ck_quote_cancel_fields CHECK ((cancel_reason IS NULL) = (cancelled_at IS NULL)),
  CONSTRAINT ck_quote_customer_cancel_motive
    CHECK (customer_cancel_motive IS NULL OR cancel_reason = 'customer_request')
);

CREATE INDEX idx_quote_quote_status_id ON quotes.quote (quote_status_id);
CREATE INDEX idx_quote_customer_id_created_at ON quotes.quote (customer_id, created_at);
CREATE INDEX idx_quote_requested_by_created_at ON quotes.quote (requested_by, created_at);
CREATE INDEX idx_quote_agency_id ON quotes.quote (agency_id);
CREATE INDEX idx_quote_cancelled_by ON quotes.quote (cancelled_by);

CREATE TABLE quotes.quote_item (
  quote_item_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  quote_id uuid NOT NULL REFERENCES quotes.quote (quote_id),
  presentation_id uuid NOT NULL,
  reference varchar(30) NOT NULL,
  description varchar(200) NOT NULL,
  units_per_box integer NOT NULL,
  boxes integer NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_quote_item_quote_presentation UNIQUE (quote_id, presentation_id),
  CONSTRAINT ck_quote_item_boxes_positive CHECK (boxes > 0),
  CONSTRAINT ck_quote_item_units_per_box_positive CHECK (units_per_box > 0)
);

CREATE INDEX idx_quote_item_presentation_id ON quotes.quote_item (presentation_id);

CREATE TABLE quotes.quote_status_history (
  quote_status_history_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  quote_id uuid NOT NULL REFERENCES quotes.quote (quote_id),
  quote_status_id smallint NOT NULL REFERENCES quotes.quote_status (quote_status_id),
  changed_by uuid,
  note varchar(250),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_quote_status_history_quote_id_created_at ON quotes.quote_status_history (quote_id, created_at);
CREATE INDEX idx_quote_status_history_quote_status_id ON quotes.quote_status_history (quote_status_id);
CREATE INDEX idx_quote_status_history_changed_by ON quotes.quote_status_history (changed_by);

COMMENT ON TABLE quotes.quote IS 'Máximo 2 abiertas (en revisión o cotizadas) por cuenta y 3 cancelaciones al día: lo valida la aplicación';
COMMENT ON COLUMN quotes.quote.customer_id IS 'Sucursal: customer_id de customers';
COMMENT ON COLUMN quotes.quote.requested_by IS 'Usuario que la envió: app_user_id de security';
COMMENT ON COLUMN quotes.quote.agency_id IS 'Agencia de la sucursal al enviarla: agency_id de locations';
COMMENT ON COLUMN quotes.quote.customer_cancel_motive IS 'Por qué la canceló el cliente, si quiso decirlo';
COMMENT ON COLUMN quotes.quote.cancelled_by IS 'app_user_id de security. Null = la plataforma';
COMMENT ON COLUMN quotes.quote_item.presentation_id IS 'presentation_id de catalog';
COMMENT ON COLUMN quotes.quote_item.description IS 'Copia del nombre al enviarla: queda como se pidió';
COMMENT ON TABLE quotes.quote_status_history IS 'Nunca se borra';

-- El número visible COT-AAAA-NNNNNN empieza en 1 cada año y puede tener huecos (06-data/modeling-conventions.md).
-- Antes de 2037 hace falta otra migración con los años siguientes.
CREATE SEQUENCE quotes.quote_number_2026_seq;
CREATE SEQUENCE quotes.quote_number_2027_seq;
CREATE SEQUENCE quotes.quote_number_2028_seq;
CREATE SEQUENCE quotes.quote_number_2029_seq;
CREATE SEQUENCE quotes.quote_number_2030_seq;
CREATE SEQUENCE quotes.quote_number_2031_seq;
CREATE SEQUENCE quotes.quote_number_2032_seq;
CREATE SEQUENCE quotes.quote_number_2033_seq;
CREATE SEQUENCE quotes.quote_number_2034_seq;
CREATE SEQUENCE quotes.quote_number_2035_seq;
CREATE SEQUENCE quotes.quote_number_2036_seq;
