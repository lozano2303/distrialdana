-- Módulo quotes: el carrito (HU-QUO-001). Generado desde distrialdana-docs, 06-data/models/07-quotes.dbml.
-- Las cotizaciones, los pedidos y los pagos llegan con sus historias. Las cajas apartadas están en
-- catalog.stock_reservation (ADR-012).

CREATE SCHEMA "quotes";

CREATE TABLE "quotes"."cart" (
  "cart_id" uuid PRIMARY KEY DEFAULT (uuidv7()),
  "app_user_id" uuid NOT NULL,
  "customer_id" uuid,
  "last_activity_at" timestamptz NOT NULL DEFAULT (now()),
  "version" bigint NOT NULL DEFAULT 0,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now())
);

CREATE TABLE "quotes"."cart_item" (
  "cart_id" uuid NOT NULL REFERENCES "quotes"."cart" ("cart_id"),
  "presentation_id" uuid NOT NULL,
  "boxes" integer NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT (now()),
  "updated_at" timestamptz NOT NULL DEFAULT (now()),
  CONSTRAINT "ck_cart_item_boxes_positive" CHECK (boxes > 0),
  PRIMARY KEY ("cart_id", "presentation_id")
);

CREATE UNIQUE INDEX "uq_cart_app_user_id" ON "quotes"."cart" ("app_user_id");

CREATE INDEX "idx_cart_customer_id" ON "quotes"."cart" ("customer_id");

CREATE INDEX "idx_cart_item_presentation_id" ON "quotes"."cart_item" ("presentation_id");

COMMENT ON TABLE "quotes"."cart" IS 'Un carrito por cuenta, para una sola sucursal a la vez (12-ux-ui/cart.md)';

COMMENT ON COLUMN "quotes"."cart"."app_user_id" IS 'Cuenta dueña: app_user_id de security';

COMMENT ON COLUMN "quotes"."cart"."customer_id" IS 'Sucursal escogida: customer_id de customers. De ella sale la agencia. Null mientras no escoja';

COMMENT ON COLUMN "quotes"."cart"."last_activity_at" IS 'Último cambio: las reservas vencen 5 minutos después';

COMMENT ON COLUMN "quotes"."cart"."version" IS 'Bloqueo optimista: es el ETag del carrito';

COMMENT ON TABLE "quotes"."cart_item" IS 'Lo que el cliente quiere, aunque la reserva haya vencido o no alcance: lo apartado está en catalog.stock_reservation';

COMMENT ON COLUMN "quotes"."cart_item"."presentation_id" IS 'presentation_id de catalog';
