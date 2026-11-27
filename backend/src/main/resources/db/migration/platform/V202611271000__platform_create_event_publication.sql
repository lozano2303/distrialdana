-- El Outbox de los eventos entre módulos (ADR-002): el registro de publicaciones de Spring Modulith.
-- Es la estructura v2 que trae spring-modulith-events-jdbc 2.2.0 (schemas/v2/schema-postgresql.sql), en el
-- schema platform (spring.modulith.events.jdbc.schema). La aplicación no la crea: la migra Flyway, como todo.

CREATE SCHEMA "platform";

CREATE TABLE "platform"."event_publication" (
  "id" uuid NOT NULL,
  "listener_id" text NOT NULL,
  "event_type" text NOT NULL,
  "serialized_event" text NOT NULL,
  "publication_date" timestamptz NOT NULL,
  "completion_date" timestamptz,
  "status" text,
  "completion_attempts" int,
  "last_resubmission_date" timestamptz,
  PRIMARY KEY ("id")
);

CREATE INDEX "event_publication_serialized_event_hash_idx" ON "platform"."event_publication" USING hash ("serialized_event");
CREATE INDEX "event_publication_by_completion_date_idx" ON "platform"."event_publication" ("completion_date");

COMMENT ON TABLE "platform"."event_publication" IS 'Outbox de Spring Modulith: cada evento con su listener; completion_date null = pendiente. El worker reenvía los pendientes y borra los completados viejos';
