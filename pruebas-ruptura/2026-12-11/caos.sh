#!/usr/bin/env bash
# Experimentos de caos (fase 4) sobre el proyecto aislado distrialdana-loadtest.
# Uso: bash caos.sh bd-caida | api-crash | cpu-limitada
# Cada uno: 60 s de estado estable -> inyecta -> observa -> retira (kill switch) -> mide recuperación.
# Kill switches:
#   bd-caida:     docker start distrialdana-loadtest-postgres-1
#   api-crash:    docker start distrialdana-loadtest-api-1
#   cpu-limitada: docker update --cpus 0.7 distrialdana-loadtest-api-1
set -u
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")"
EXP=$1
OUT=resultados/caos-$EXP.log
API=distrialdana-loadtest-api-1
PG=distrialdana-loadtest-postgres-1
NET=distrialdana-loadtest_default
log() { echo "$(date +%T) $*" | tee -a "$OUT"; }
: > "$OUT"

# Sonda: health y una consulta del catálogo cada 2 s, desde la red interna
docker rm -f sonda-caos >/dev/null 2>&1
docker run -d --name sonda-caos --network $NET --entrypoint sh curlimages/curl:8.23.0 -c '
while true; do
  h=$(curl -s -m 5 -o /tmp/h -w "%{http_code}" http://api:8080/actuator/health/readiness)
  c=$(curl -s -m 5 -o /dev/null -w "%{http_code}:%{time_total}" "http://api:8080/api/v1/catalog/products?q=galletas")
  echo "$(date +%T) readiness=$h $(head -c 60 /tmp/h) catalogo=$c"
  sleep 2
done' >/dev/null

# Carga de fondo: 10 req/s, 6 min (mezcla sin botnet)
docker run -d --rm --name k6-caos-$EXP --network $NET -v "C:/dev-kriztoff/distrialdana/pruebas-ruptura/2026-12-11:/work" \
  -e PERFIL=fondo -e RATE=10 -e DURACION=6m -e SALIDA=k6-caos-$EXP grafana/k6:2.4.0 run --quiet \
  --out csv=/work/resultados/serie-caos-$EXP.csv.gz /work/k6-ruptura.js >/dev/null
SINCE=$(date -u +%Y-%m-%dT%H:%M:%SZ)
log "estado estable (60 s)"; sleep 60

case $EXP in
  bd-caida)
    log "INYECTA: docker stop $PG"; docker stop $PG >/dev/null
    sleep 60
    log "RETIRA: docker start $PG"; docker start $PG >/dev/null ;;
  api-crash)
    # Mata el proceso de Java desde el host (como un crash o el OOM killer). Un `docker kill` cuenta como parada
    # manual y Docker no aplica la política de reinicio; así se prueba la política de verdad (F-02)
    PID=$(docker inspect $API --format '{{.State.Pid}}'); ANTES=$(docker inspect $API --format '{{.RestartCount}}')
    log "INYECTA: kill -9 al proceso de la API (pid $PID en la VM de Docker; simula caída / OOM)"
    docker run --rm --pid=host --privileged alpine:3.22 kill -9 "$PID" >/dev/null
    # Sin docker start: debe volver sola. El arranque manual queda solo como kill switch si a los 90 s no volvió
    for i in $(seq 1 45); do sleep 2
      [ "$(docker inspect $API --format '{{.RestartCount}}')" -gt "$ANTES" ] \
        && [ "$(docker inspect $API --format '{{.State.Health.Status}}')" = healthy ] && break
    done
    log "estado tras $((i*2)) s: $(docker inspect $API --format '{{.State.Status}} salud={{.State.Health.Status}} restarts={{.RestartCount}} policy={{.HostConfig.RestartPolicy.Name}}')"
    if [ "$(docker inspect $API --format '{{.State.Status}}')" != running ]; then
      log "RETIRA (kill switch): docker start $API"; docker start $API >/dev/null
    fi ;;
  cpu-limitada)
    log "INYECTA: docker update --cpus 0.25 $API"; docker update --cpus 0.25 $API >/dev/null
    sleep 120
    log "RETIRA: docker update --cpus 0.7 $API"; docker update --cpus 0.7 $API >/dev/null ;;
esac

# Recuperación: hasta 5 min esperando readiness=200 y catálogo 200
T0=$(date +%s)
while true; do
  l=$(docker logs --tail 1 sonda-caos 2>&1)
  if echo "$l" | grep -q 'readiness=200.*catalogo=200'; then
    log "RECUPERADO en $(( $(date +%s) - T0 )) s tras retirar la falla: $l"; break; fi
  if [ $(( $(date +%s) - T0 )) -gt 300 ]; then log "NO SE RECUPERÓ en 5 min (CRÍTICO): $l"; break; fi
  sleep 2
done
sleep 30
docker logs sonda-caos > resultados/sonda-$EXP.txt 2>&1
docker rm -f sonda-caos >/dev/null
docker logs --since "$SINCE" $API > resultados/api-log-caos-$EXP.txt 2>&1
docker wait k6-caos-$EXP >/dev/null 2>&1
log "fin; api: $(docker inspect $API --format '{{.State.Status}}'), pg: $(docker inspect $PG --format '{{.State.Health.Status}}')"
