# Pruebas de carga

Escenarios de k6 del catálogo con los límites del plan KVM 2. Diseño, metas y cómo se registra el resultado:
distrialdana-docs, `11-quality/performance-testing.md`.

| Archivo | Qué es |
|---------|--------|
| `flows.js` | Las tareas que imitan a un tendero (recorrer 78 %, buscar 22 %), las metas y el resumen |
| `k6-01-smoke.js` | Humo: 5 usuarios, 1 min. Corre antes que los demás |
| `k6-02-load.js` | Carga: 400 usuarios, 30 min |
| `k6-03-stress.js` | Estrés: de 200 a 3.000 usuarios y vuelta a 200 para ver si se recupera |
| `k6-04-peak.js` | Pico: de 50 a 1.200 usuarios en 2 min, 15 min |
| `data/catalog.sql` | Catálogo ficticio con el volumen de los supuestos (2.500 presentaciones) |
| `results/` | Resúmenes de k6; no se suben |

Por ahora solo el catálogo: el carrito y las cotizaciones entran con la v0.2.

## Cómo se corre

Desde la raíz del monorepo. Todo va en un proyecto de Compose aparte (`distrialdana-loadtest`), sin puertos
publicados, para no tocar la base local. Los límites de CPU y memoria están en `infra/compose.loadtest.yaml`.

```powershell
docker compose --env-file .env -p distrialdana-loadtest -f infra/compose.yaml -f infra/compose.loadtest.yaml up -d --build api
```

```powershell
docker compose --env-file .env -p distrialdana-loadtest -f infra/compose.yaml -f infra/compose.loadtest.yaml run --rm k6 run --quiet k6-01-smoke.js
```

La primera vez construye la imagen de la API y carga los datos. k6 espera a que la API responda antes de empezar.
Para los otros escenarios se cambia el archivo; `-e USERS=...` cambia los usuarios de la carga y el pico.

Mientras corre, la CPU y la memoria de cada contenedor:

```powershell
docker stats --format "{{.Name}} {{.CPUPerc}} {{.MemUsage}}"
```

Y qué consultas gastan la base, con `pg_stat_statements` (en un volumen creado antes de que existiera, se crea una
vez con `create extension if not exists pg_stat_statements;`):

```powershell
docker compose --env-file .env -p distrialdana-loadtest -f infra/compose.yaml -f infra/compose.loadtest.yaml exec postgres sh -c 'psql -U "$POSTGRES_USER" -d distrialdana -c "select calls, round(total_exec_time) as total_ms, round(mean_exec_time::numeric, 2) as mean_ms, left(query, 80) from pg_stat_statements order by total_exec_time desc limit 10"'
```

Para borrar todo, datos incluidos:

```powershell
docker compose --env-file .env -p distrialdana-loadtest -f infra/compose.yaml -f infra/compose.loadtest.yaml down -v
```

## Qué tener en cuenta

- **Es una aproximación del VPS.** El límite de CPU reparte el tiempo, pero cada núcleo de este equipo puede ser más o
  menos rápido que uno del VPS. La memoria sí se limita igual.
- **El equipo quieto mientras corre**, conectado y sin suspenderse: otro programa con la CPU empeora los números.
- **El límite de peticiones por IP está apagado** en esta API, porque todos los usuarios virtuales salen de la misma IP.
- **Sin imágenes:** en producción las sirve la CDN y no pasan por la API.
