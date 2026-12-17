-- El chat de la cotización (HU-QUO-008, 12-ux-ui/quote-chat.md). Desde distrialdana-docs, 06-data/models/07-quotes.dbml.
-- Un mensaje no se edita ni se borra. notified_at lo pone el worker al revisar los que llevan 1 minuto sin leer.

CREATE TYPE quotes.message_sender_enum AS ENUM ('customer', 'advisor', 'system');

CREATE TABLE quotes.quote_message (
  quote_message_id uuid PRIMARY KEY DEFAULT uuidv7(),
  quote_id uuid NOT NULL REFERENCES quotes.quote (quote_id),
  sender_type quotes.message_sender_enum NOT NULL,
  sender_app_user_id uuid,
  body text NOT NULL,
  quick_action varchar(30),
  read_at timestamptz,
  notified_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_quote_message_sender CHECK ((sender_type = 'system') = (sender_app_user_id IS NULL)),
  CONSTRAINT ck_quote_message_body_length CHECK (length(body) BETWEEN 1 AND 2000)
);

CREATE INDEX idx_quote_message_quote_id_created_at ON quotes.quote_message (quote_id, created_at);
CREATE INDEX idx_quote_message_sender_app_user_id ON quotes.quote_message (sender_app_user_id);
CREATE INDEX idx_quote_message_unnotified ON quotes.quote_message (created_at)
  WHERE read_at IS NULL AND notified_at IS NULL AND sender_type <> 'system';

COMMENT ON TABLE quotes.quote_message IS 'Solo lo ven el cliente de la cotización y el asesor que la atiende. Nunca se borra';
COMMENT ON COLUMN quotes.quote_message.sender_app_user_id IS 'app_user_id de security. Null si lo envía la plataforma';
COMMENT ON COLUMN quotes.quote_message.quick_action IS 'Opción rápida usada: ask (pregunta lista del cliente)';
COMMENT ON COLUMN quotes.quote_message.read_at IS 'Cuándo lo leyó la otra persona. Null en los del sistema';
COMMENT ON COLUMN quotes.quote_message.notified_at IS 'Cuándo el worker revisó que llevaba 1 minuto sin leer, haya avisado o no';
