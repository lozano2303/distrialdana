-- El pago por transferencia en la pasarela (HU-QUO-004, 12-ux-ui/quote-confirm.md#c3-pagar-por-transferencia).
-- Desde distrialdana-docs, 06-data/models/07-quotes.dbml. Nunca se guardan datos de tarjetas ni del banco.

CREATE TYPE quotes.payment_status_enum AS ENUM ('pending', 'approved', 'declined', 'failed', 'cancelled', 'refunded');

CREATE TABLE quotes.order_payment (
  order_payment_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  customer_order_id uuid NOT NULL REFERENCES quotes.customer_order (customer_order_id),
  gateway varchar(40) NOT NULL,
  gateway_reference varchar(100) NOT NULL,
  amount numeric(14,2) NOT NULL,
  status quotes.payment_status_enum NOT NULL DEFAULT 'pending',
  gateway_method varchar(10) NOT NULL,
  last_sequence integer NOT NULL DEFAULT 0,
  status_detail varchar(250),
  paid_at timestamptz,
  refunded_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_order_payment_gateway_reference UNIQUE (gateway, gateway_reference),
  CONSTRAINT ck_order_payment_amount_positive CHECK (amount > 0),
  CONSTRAINT ck_order_payment_last_sequence CHECK (last_sequence >= 0),
  CONSTRAINT ck_order_payment_paid_at CHECK (status <> 'approved' OR paid_at IS NOT NULL),
  CONSTRAINT ck_order_payment_refunded_at CHECK (status <> 'refunded' OR refunded_at IS NOT NULL)
);

CREATE INDEX idx_order_payment_customer_order_id ON quotes.order_payment (customer_order_id);
-- Un solo pago aprobado por pedido
CREATE UNIQUE INDEX uq_order_payment_approved ON quotes.order_payment (customer_order_id) WHERE status = 'approved';

CREATE TABLE quotes.payment_webhook_event (
  payment_webhook_event_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  gateway varchar(40) NOT NULL,
  event_id varchar(100) NOT NULL,
  gateway_reference varchar(100) NOT NULL,
  order_payment_id bigint REFERENCES quotes.order_payment (order_payment_id),
  event_type varchar(40) NOT NULL,
  sequence integer NOT NULL,
  outcome varchar(20) NOT NULL,
  received_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_payment_webhook_event_gateway_event_id UNIQUE (gateway, event_id),
  CONSTRAINT ck_payment_webhook_event_outcome CHECK (outcome IN ('applied', 'stale', 'unknown_payment', 'amount_mismatch'))
);

CREATE INDEX idx_payment_webhook_event_order_payment_id ON quotes.payment_webhook_event (order_payment_id);

COMMENT ON TABLE quotes.order_payment IS 'Un intento de pago en la pasarela. Varios por pedido; solo uno aprobado';
COMMENT ON COLUMN quotes.order_payment.gateway IS 'capysoft_sandbox en pruebas (ADR-007)';
COMMENT ON COLUMN quotes.order_payment.gateway_reference IS 'paymentId de la pasarela';
COMMENT ON COLUMN quotes.order_payment.gateway_method IS 'Método en la pasarela: PSE';
COMMENT ON COLUMN quotes.order_payment.last_sequence IS 'sequence del último aviso aplicado; uno menor no cambia el estado';
COMMENT ON TABLE quotes.payment_webhook_event IS 'Un registro por aviso firmado. Con event_id repetido no se aplica nada. No guarda el cuerpo';
COMMENT ON COLUMN quotes.payment_webhook_event.order_payment_id IS 'Null si no se reconoce el paymentId';
