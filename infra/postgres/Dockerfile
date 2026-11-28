# PostgreSQL con pgBackRest para el respaldo continuo (13-operations/backup-and-recovery.md).
# pgBackRest sale del repositorio de PostgreSQL (apt.postgresql.org), que ya trae la imagen oficial.
FROM postgres:18

RUN apt-get update \
 && apt-get install -y --no-install-recommends pgbackrest ca-certificates \
 && rm -rf /var/lib/apt/lists/*
