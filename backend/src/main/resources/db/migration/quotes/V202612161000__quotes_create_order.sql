-- Confirmar la cotización como pedido (HU-QUO-004). Desde distrialdana-docs, 06-data/models/07-quotes.dbml.
-- Los pagos en línea (order_payment y payment_webhook_event) llegan con su entrega; el ciclo del pedido, con HU-QUO-009.

CREATE TYPE quotes.delivery_type_enum AS ENUM ('registered_address', 'other_address');

CREATE TABLE quotes.order_status (
  order_status_id smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  code varchar(30) NOT NULL,
  name varchar(60) NOT NULL,
  is_final boolean NOT NULL DEFAULT false,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_order_status_code UNIQUE (code)
);

INSERT INTO quotes.order_status (code, name, is_final) VALUES
  ('confirmed', 'Confirmado', false),
  ('preparing', 'En alistamiento', false),
  ('dispatched', 'Despachado', false),
  ('delivered', 'Entregado', true),
  ('cancelled', 'Cancelado', true),
  ('rejected_at_delivery', 'Rechazado en la entrega', true);

CREATE TABLE quotes.payment_method (
  payment_method_id smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  code varchar(30) NOT NULL,
  name varchar(60) NOT NULL,
  is_online boolean NOT NULL DEFAULT false,
  is_active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_payment_method_code UNIQUE (code)
);

INSERT INTO quotes.payment_method (code, name, is_online) VALUES
  ('cash_on_delivery', 'Contra entrega', false),
  ('bank_transfer', 'Transferencia', true);

CREATE TABLE quotes.customer_order (
  customer_order_id uuid PRIMARY KEY DEFAULT uuidv7(),
  order_number varchar(20) NOT NULL,
  quote_id uuid NOT NULL REFERENCES quotes.quote (quote_id),
  order_status_id smallint NOT NULL REFERENCES quotes.order_status (order_status_id),
  customer_id uuid NOT NULL,
  confirmed_by uuid NOT NULL,
  payment_method_id smallint NOT NULL REFERENCES quotes.payment_method (payment_method_id),
  delivery_type quotes.delivery_type_enum NOT NULL,
  delivery_address varchar(200),
  delivery_municipality_id smallint,
  delivery_note varchar(250),
  delivery_confirmed_by uuid,
  delivery_confirmed_at timestamptz,
  subtotal_amount numeric(14,2) NOT NULL,
  tax_amount numeric(14,2) NOT NULL,
  total_amount numeric(14,2) NOT NULL,
  rejection_reason varchar(250),
  cancelled_at timestamptz,
  version integer NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_customer_order_order_number UNIQUE (order_number),
  CONSTRAINT uq_customer_order_quote_id UNIQUE (quote_id),
  CONSTRAINT ck_customer_order_number_format CHECK (order_number ~ '^PED-[0-9]{4}-[0-9]{6}$'),
  CONSTRAINT ck_customer_order_amounts CHECK (
    subtotal_amount >= 0 AND tax_amount >= 0 AND total_amount = subtotal_amount + tax_amount),
  CONSTRAINT ck_customer_order_other_address CHECK (
    delivery_type = 'registered_address'
    OR (delivery_address IS NOT NULL AND delivery_municipality_id IS NOT NULL))
);

CREATE INDEX idx_customer_order_order_status_id ON quotes.customer_order (order_status_id);
CREATE INDEX idx_customer_order_customer_id_created_at ON quotes.customer_order (customer_id, created_at);
CREATE INDEX idx_customer_order_confirmed_by ON quotes.customer_order (confirmed_by);
CREATE INDEX idx_customer_order_payment_method_id ON quotes.customer_order (payment_method_id);
CREATE INDEX idx_customer_order_delivery_municipality_id ON quotes.customer_order (delivery_municipality_id);
CREATE INDEX idx_customer_order_delivery_confirmed_by ON quotes.customer_order (delivery_confirmed_by);

CREATE TABLE quotes.order_status_history (
  order_status_history_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  customer_order_id uuid NOT NULL REFERENCES quotes.customer_order (customer_order_id),
  order_status_id smallint NOT NULL REFERENCES quotes.order_status (order_status_id),
  changed_by uuid,
  note varchar(250),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_order_status_history_order_id_created_at ON quotes.order_status_history (customer_order_id, created_at);
CREATE INDEX idx_order_status_history_order_status_id ON quotes.order_status_history (order_status_id);
CREATE INDEX idx_order_status_history_changed_by ON quotes.order_status_history (changed_by);

COMMENT ON TABLE quotes.customer_order IS 'Se llama customer_order porque "order" es palabra reservada. Un pedido por cotización';
COMMENT ON COLUMN quotes.customer_order.customer_id IS 'Sucursal: customer_id de customers';
COMMENT ON COLUMN quotes.customer_order.confirmed_by IS 'Usuario que confirmó: app_user_id de security';
COMMENT ON COLUMN quotes.customer_order.delivery_address IS 'Solo en other_address. Dato personal';
COMMENT ON COLUMN quotes.customer_order.delivery_municipality_id IS 'municipality_id de locations. Solo en other_address';
COMMENT ON COLUMN quotes.customer_order.delivery_confirmed_by IS 'Asesor que confirmó la otra dirección';
COMMENT ON COLUMN quotes.customer_order.subtotal_amount IS 'Copia de la cotización';
COMMENT ON COLUMN quotes.customer_order.created_at IS 'Cuándo se confirmó';
COMMENT ON TABLE quotes.order_status_history IS 'Nunca se borra';

-- El número visible PED-AAAA-NNNNNN empieza en 1 cada año y puede tener huecos (06-data/modeling-conventions.md).
-- Antes de 2037 hace falta otra migración con los años siguientes.
CREATE SEQUENCE quotes.order_number_2026_seq;
CREATE SEQUENCE quotes.order_number_2027_seq;
CREATE SEQUENCE quotes.order_number_2028_seq;
CREATE SEQUENCE quotes.order_number_2029_seq;
CREATE SEQUENCE quotes.order_number_2030_seq;
CREATE SEQUENCE quotes.order_number_2031_seq;
CREATE SEQUENCE quotes.order_number_2032_seq;
CREATE SEQUENCE quotes.order_number_2033_seq;
CREATE SEQUENCE quotes.order_number_2034_seq;
CREATE SEQUENCE quotes.order_number_2035_seq;
CREATE SEQUENCE quotes.order_number_2036_seq;
