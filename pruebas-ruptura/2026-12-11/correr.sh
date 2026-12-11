#!/usr/bin/env bash
# Uso: bash correr.sh <perfil> <salida> [args extra de docker -e]
set -u
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")"
P=$1; S=$2; shift 2
OUT=resultados
echo "time,container,cpu,mem" > $OUT/stats-$S.csv
( while true; do docker stats --no-stream --format "{{.Name}},{{.CPUPerc}},{{.MemUsage}}" | grep -E 'loadtest|k6' | sed "s|^|$(date +%H:%M:%S),|" >> $OUT/stats-$S.csv; sleep 10; done ) &
W=$!
SINCE=$(date -u +%Y-%m-%dT%H:%M:%SZ)
docker run --rm --name k6-$S --network distrialdana-loadtest_default -v "C:/dev-kriztoff/distrialdana/pruebas-ruptura/2026-12-11:/work" \
  -e PERFIL=$P -e SALIDA=k6-$S "$@" grafana/k6:2.4.0 run --quiet --out csv=/work/resultados/serie-$S.csv.gz /work/k6-ruptura.js > $OUT/k6-$S.txt 2>&1
echo "k6 exit=$?" >> $OUT/k6-$S.txt
kill $W
docker logs --since "$SINCE" distrialdana-loadtest-api-1 > $OUT/api-log-$S.txt 2>&1
docker inspect distrialdana-loadtest-api-1 --format 'api: {{.State.Status}} oom={{.State.OOMKilled}} restarts={{.RestartCount}} exit={{.State.ExitCode}}' >> $OUT/k6-$S.txt
