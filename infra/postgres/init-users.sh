#!/bin/sh
# Crea los dos usuarios de la base (06-data/migration-strategy.md):
# - el de migraciones es dueño de la base y crea las tablas;
# - el de la aplicación solo lee y escribe datos.
# Corre una sola vez, cuando el volumen de PostgreSQL está vacío.
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -v db="$POSTGRES_DB" \
  -v flyway_user="$FLYWAY_USER" -v flyway_password="$FLYWAY_PASSWORD" \
  -v app_user="$APP_DB_USER" -v app_password="$APP_DB_PASSWORD" <<'SQL'
create role :"flyway_user" login password :'flyway_password';
create role :"app_user" login password :'app_password';

alter database :"db" owner to :"flyway_user";
grant connect on database :"db" to :"app_user";
alter schema public owner to :"flyway_user";
grant usage on schema public to :"app_user";

-- Todo lo que cree el usuario de migraciones queda disponible para la aplicación
alter default privileges for role :"flyway_user" grant usage on schemas to :"app_user";
alter default privileges for role :"flyway_user" grant select, insert, update, delete on tables to :"app_user";
alter default privileges for role :"flyway_user" grant usage, select on sequences to :"app_user";

-- No es una extensión "trusted": la crea el superusuario. Se carga con shared_preload_libraries (compose.yaml)
create extension if not exists pg_stat_statements;
SQL
