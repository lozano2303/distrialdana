-- Extensiones que usan los modelos (06-data/migration-strategy.md, orden de la primera versión).
-- uuidv7() ya viene en PostgreSQL 18.
create extension if not exists citext;
create extension if not exists pg_trgm;
create extension if not exists unaccent;
