#!/usr/bin/env bash
# La carga del carrito (distrialdana-docs, 11-quality/performance-testing.md#carga-del-carrito), con el reparto del KVM 4:
# la última caja tres veces, el catálogo solo, el catálogo con sesión y carrito, y el stock en vivo. Tarda unos 80 minutos.
# Desde la raíz del monorepo:
#   bash load-tests/run-cart.sh            todo
#   bash load-tests/run-cart.sh last-box   solo una parte: last-box, baseline, mix o live
# Deja en load-tests/results/ lo mismo que run-all.sh, más las consultas que gastaron la base y en qué esperó (waits-*.csv).
# Va en su propio proyecto de Compose, que se borra al final con: docker compose -p distrialdana-cartload down -v
set -u
# En Git Bash (Windows), que no convierta las rutas del contenedor (/results) en rutas de Windows
export MSYS_NO_PATHCONV=1
export LOADTEST_POSTGRES_CPUS="${LOADTEST_POSTGRES_CPUS:-1.40}" LOADTEST_API_CPUS="${LOADTEST_API_CPUS:-1.20}"
cd "$(dirname "$0")/.."

PROJECT=distrialdana-cartload
RESULTS=load-tests/results
COMPOSE=(docker compose --env-file .env -p "$PROJECT" -f infra/compose.yaml -f infra/compose.loadtest.yaml --profile live)
PAUSE=${PAUSE:-60}
PARTS=${*:-last-box baseline mix live}
mkdir -p "$RESULTS"
log() { echo "$(date '+%H:%M:%S') $*" | tee -a "$RESULTS/run-cart.log"; }
sql() { docker exec -i "$PROJECT-postgres-1" sh -c 'psql -q -At -F , -U "$POSTGRES_USER" -d distrialdana'; }

# Deja los carritos y las reservas vacíos, y las cuentas de la base en cero. Es la base de la prueba, no la local
clean() {
  sql >> "$RESULTS/run-cart.log" 2>&1 <<'SQL'
truncate catalog.stock_reservation, quotes.cart_item, quotes.cart;
select pg_stat_statements_reset();
SQL
}

# CPU y memoria de cada contenedor, cada 5 segundos
watch_stats() {
  echo "time,container,cpu,mem_usage,mem_percent" > "$1"
  while true; do
    docker stats --no-stream --format "{{.Name}},{{.CPUPerc}},{{.MemUsage}},{{.MemPerc}}" \
      | grep "$PROJECT" | sed "s|^|$(date '+%H:%M:%S'),|" >> "$1"
    sleep 5
  done
}

# En qué está esperando la base, 4 veces por segundo. Dentro de la base para no pagar una conexión por muestra.
# Los avisos se forman en un bloqueo de tipo object sobre la base entera (ADR-016)
watch_waits() {
  docker exec -i "$PROJECT-postgres-1" sh -c 'psql -q -At -F , -U "$POSTGRES_USER" -d distrialdana' > "$1" <<'SQL'
select now()::time(1), coalesce(wait_event_type, 'CPU'), coalesce(wait_event, ''), count(*)
from pg_stat_activity
where state = 'active' and pid <> pg_backend_pid() and datname = current_database()
group by 2, 3 \watch 0.25
SQL
}

run() {
  local name=$1 script=$2
  shift 2
  clean
  log "Empieza $name"
  watch_stats "$RESULTS/stats-$name.csv" & local stats=$!
  watch_waits "$RESULTS/waits-$name.csv" 2>/dev/null & local waits=$!
  "${COMPOSE[@]}" run --rm --no-deps --name "$PROJECT-k6-$name" k6 run --quiet "$@" \
    --out "csv=/results/$name.csv.gz" "$script" > "$RESULTS/$name.txt" 2>&1
  local code=$?
  kill "$stats" "$waits" 2>/dev/null
  echo "select pg_terminate_backend(pid) from pg_stat_activity where query like '%wait_event_type%' and pid <> pg_backend_pid();" | sql > /dev/null
  sql > "$RESULTS/queries-$name.csv" <<'SQL'
select calls, round(total_exec_time), round(mean_exec_time::numeric, 2), round(max_exec_time::numeric),
  left(regexp_replace(query, '[\s,]+', ' ', 'g'), 160)
from pg_stat_statements order by total_exec_time desc limit 25;
SQL
  log "Termina $name con código $code (0 pasa, 99 no cumple alguna meta)"
  grep -v "level=" "$RESULTS/$name.txt" | tail -18 | tee -a "$RESULTS/run-cart.log"
  sleep "$PAUSE"
}

log "Levanta la API, el tiempo real y el worker con los límites del KVM 4"
"${COMPOSE[@]}" up -d api realtime worker >> "$RESULTS/run-cart.log" 2>&1 || { log "No arrancó"; exit 1; }

# La API recién arrancada es lenta: un minuto de uso normal antes de medir
log "Calentamiento"
"${COMPOSE[@]}" run --rm --no-deps k6 run --quiet -e CUSTOMERS=1 -e USERS=200 -e DURATION=1m k6-02-load.js > "$RESULTS/warmup.txt" 2>&1

for part in $PARTS; do
  case $part in
    last-box) for i in 1 2 3; do PAUSE=10 run "k6-06-last-box-$i" k6-06-last-box.js; done ;;
    # El mismo estrés de la tercera medición: de 200 a 2.600 de a 300, con los datos de hoy, para comparar parejo
    baseline) run k6-03-baseline k6-03-stress.js -e MAX="${STRESS_MAX:-2600}" ;;
    mix) run k6-03-mix k6-03-stress.js -e MAX="${STRESS_MAX:-2600}" -e CUSTOMERS=1 ;;
    live) run k6-07-live-stock k6-07-live-stock.js -e SECONDS="${LIVE_SECONDS:-1200}" ;;
    *) log "No conozco $part" ;;
  esac
done

log "Estado final de los contenedores"
"${COMPOSE[@]}" ps -a --format "{{.Name}} {{.Status}}" | tee -a "$RESULTS/run-cart.log"
log "Listo"
