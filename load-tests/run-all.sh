#!/usr/bin/env bash
# Corre carga, pico y estrés seguidos, con pausas entre cada uno, y guarda los resultados en load-tests/results/.
# Tarda unos 75 minutos. Desde la raíz del monorepo, con el humo ya pasado:
#   bash load-tests/run-all.sh
# Por cada escenario deja: el resumen de k6 (.json y .txt), la serie de tiempo (.csv.gz) y docker stats cada 5 s (stats-*.csv).
set -u
# En Git Bash (Windows), que no convierta las rutas del contenedor (/results) en rutas de Windows
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."

RESULTS=load-tests/results
COMPOSE=(docker compose --env-file .env -p distrialdana-loadtest -f infra/compose.yaml -f infra/compose.loadtest.yaml)
PAUSE=${PAUSE:-180}
mkdir -p "$RESULTS"
log() { echo "$(date '+%H:%M:%S') $*" | tee -a "$RESULTS/run-all.log"; }

# CPU y memoria de cada contenedor de la prueba, cada 5 segundos, mientras corre un escenario
watch_stats() {
  local out="$RESULTS/stats-$1.csv"
  echo "time,container,cpu,mem_usage,mem_percent" > "$out"
  while true; do
    docker stats --no-stream --format "{{.Name}},{{.CPUPerc}},{{.MemUsage}},{{.MemPerc}}" \
      | grep -E 'distrialdana-loadtest|loadtest-k6' | sed "s|^|$(date '+%H:%M:%S'),|" >> "$out"
    sleep 5
  done
}

run() {
  local name=$1
  shift
  log "Empieza $name"
  watch_stats "$name" &
  local stats=$!
  "${COMPOSE[@]}" run --rm --name "loadtest-k6-$name" k6 run --quiet "$@" \
    --out "csv=/results/$name.csv.gz" "$name.js" > "$RESULTS/$name.txt" 2>&1
  local code=$?
  kill "$stats" 2>/dev/null
  log "Termina $name con código $code (0 pasa, 99 no cumple alguna meta)"
  tail -12 "$RESULTS/$name.txt" | tee -a "$RESULTS/run-all.log"
}

log "Levanta la API con los límites del KVM 2"
"${COMPOSE[@]}" up -d api >> "$RESULTS/run-all.log" 2>&1

# Volumen: unos 12.000 clientes en 4 agencias más los empleados. Carga: 1.000 a la vez (8 %), pico: 3.000 (25 %),
# estrés: de 1.000 a 6.000. Se cambian con LOAD_USERS, PEAK_USERS y STRESS_MAX
run k6-02-load -e USERS="${LOAD_USERS:-1000}" -e DURATION="${LOAD_DURATION:-20m}"
log "Pausa de $PAUSE s"; sleep "$PAUSE"
run k6-04-peak -e USERS="${PEAK_USERS:-3000}"
log "Pausa de $PAUSE s"; sleep "$PAUSE"
# El estrés va de último: puede tumbar la API
run k6-03-stress -e START=1000 -e STEP=500 -e MAX="${STRESS_MAX:-6000}"

log "Estado final de los contenedores"
"${COMPOSE[@]}" ps -a --format "{{.Name}} {{.Status}}" | tee -a "$RESULTS/run-all.log"
log "Listo"
