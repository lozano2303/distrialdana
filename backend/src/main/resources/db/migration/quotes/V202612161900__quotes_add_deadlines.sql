-- Los plazos de las cotizaciones (HU-QUO-013 y HU-QUO-015, 12-ux-ui/quote-deadlines.md): cada plazo es una hora
-- exacta, calculada en horario laboral, que el worker revisa cada minuto. Cada fecha queda en null cuando la
-- cotización sale del estado que la usa, así los índices parciales solo guardan lo pendiente. Las cotizaciones que ya
-- estaban abiertas quedan sin plazos: el worker se los pone la primera vez que las ve.

ALTER TABLE quotes.quote
  ADD COLUMN next_reminder_at timestamptz,
  ADD COLUMN reminders_sent smallint NOT NULL DEFAULT 0,
  ADD COLUMN review_expires_at timestamptz,
  ADD COLUMN offer_reminder_at timestamptz,
  ADD COLUMN offer_reminder_sent boolean NOT NULL DEFAULT false,
  ADD COLUMN offer_expires_at timestamptz,
  ADD CONSTRAINT ck_quote_reminders_sent_range CHECK (reminders_sent BETWEEN 0 AND 2);

CREATE INDEX idx_quote_next_reminder_at ON quotes.quote (next_reminder_at) WHERE next_reminder_at IS NOT NULL;
CREATE INDEX idx_quote_review_expires_at ON quotes.quote (review_expires_at) WHERE review_expires_at IS NOT NULL;
CREATE INDEX idx_quote_offer_reminder_at ON quotes.quote (offer_reminder_at) WHERE offer_reminder_at IS NOT NULL;
CREATE INDEX idx_quote_offer_expires_at ON quotes.quote (offer_expires_at) WHERE offer_expires_at IS NOT NULL;

-- El horario laboral. Una fila sin agencia aplica a todas; si una agencia tiene filas propias, mandan las suyas.
CREATE TABLE quotes.business_hours (
  business_hours_id smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  agency_id smallint,
  day_of_week smallint NOT NULL,
  opens_at time NOT NULL,
  closes_at time NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_business_hours_agency_day_opens UNIQUE NULLS NOT DISTINCT (agency_id, day_of_week, opens_at),
  CONSTRAINT ck_business_hours_day_of_week_range CHECK (day_of_week BETWEEN 1 AND 7),
  CONSTRAINT ck_business_hours_closes_after_opens CHECK (closes_at > opens_at)
);

-- Días extra sin atención, como un cierre de la empresa. Los festivos de Colombia los calcula el backend.
CREATE TABLE quotes.non_working_day (
  non_working_day_id smallint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  day date NOT NULL,
  description varchar(80) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_non_working_day_day UNIQUE (day)
);

-- La propuesta, para todas las agencias (por confirmar, Q-010): lunes a viernes 7:30–11:30 y 13:30–17:00, sábado
-- 7:30–11:30. El domingo no tiene filas.
INSERT INTO quotes.business_hours (agency_id, day_of_week, opens_at, closes_at)
SELECT null, d, s.opens_at, s.closes_at
FROM generate_series(1, 5) AS d,
  (VALUES (time '07:30', time '11:30'), (time '13:30', time '17:00')) AS s (opens_at, closes_at);

INSERT INTO quotes.business_hours (agency_id, day_of_week, opens_at, closes_at)
VALUES (null, 6, time '07:30', time '11:30');
