# Tarea: corregir los fallos encontrados en las pruebas de ruptura de distrialdana

Contexto: el 2026-12-11 se hicieron pruebas de carga (k6) y de caos (Docker) sobre el backend de distrialdana:
Java 25, Spring Boot 4, monolito modular con Spring Modulith, PostgreSQL 18, Hikari por defecto (10 conexiones),
Argon2id para contraseñas. Se usó el proyecto de Compose aislado `distrialdana-loadtest`, con los límites del
KVM 2: API con 0,7 CPU y 2 GB.
Los scripts y resultados están en `pruebas-ruptura/2026-12-11/` (`k6-ruptura.js`, `endpoints.json`, `abuso.sh`,
`caos.sh`, `resultados/`). El informe completo está en `pruebas-ruptura/2026-12-11/INFORME.md`.

Abajo están los hallazgos ordenados por prioridad. Para cada uno:
1. Escribe primero una prueba que reproduzca el fallo (TDD) cuando sea posible.
2. Aplica el arreglo mínimo.
3. Verifica con el "Criterio de hecho".

No hagas commit ni push sin que te lo pida. Si un arreglo exige una decisión de arquitectura, detente y
propónla como ADR corto en vez de implementarla. Si el arreglo cambia una regla, un contrato o la operación,
el documento correspondiente de `C:\dev-kriztoff\distrialdana-docs` cambia en el mismo trabajo.

---

## [F-01] Un login distribuido agota el pool de BD y tumba toda la API — CRÍTICO

- **Qué falló:** con ~12 logins/s desde IPs distintas (correos inexistentes), el login pasó de p95 = 39 ms a
  p95 = 30 s, con 24 % y luego 96 % de peticiones sin respuesta. En la mezcla 85 % catálogo + 15 % login, el
  **catálogo también cayó**: p95 de 30 s y 48 % de errores desde ~50 req/s totales, cuando solo aguanta ~277 req/s.
  La memoria de la API subió a 1,78 GiB de 2 GiB.
- **Cómo se provocó:** desde `pruebas-ruptura/2026-12-11`, con el proyecto aislado arriba:
  `MSYS_NO_PATHCONV=1 bash correr.sh login login-botnet -e BOTNET=1` (escalones de 2/5/10/20/40 req/s) y
  `bash correr.sh estres estres-mezcla -e BOTNET=1 -e RPS_ESPERADO=20`. `BOTNET=1` pone un `X-Forwarded-For`
  aleatorio, al que Tomcat le cree desde la red de Docker.
- **Dónde:** `backend/src/main/java/co/distrialdana/security/service/SessionService.java:115`
  (`@Transactional(noRollbackFor = ApiException.class)` sobre `login`), con el hash en las líneas `:122` y `:134`.
  Lo mismo pasa en `:215` (reautenticación), en `RegistrationService.java:121` y en `VerificationCodes.java:50` y
  `:63`. El costo está en `PasswordHashingConfiguration.java:25` (19 MiB por hash).
- **Evidencia:**
  ```
  HikariPool-1 - Connection is not available, request timed out after 30000ms (total=10, active=10, idle=0, waiting=189)
  CPU API ~68 % (techo de 0,7) · CPU Postgres 2–6 % · memoria API 0,6 → 1,71 GiB
  nivel 10 req/s: p95 39 ms, 0 % err | nivel 20 (logra 12,1): p95 30001 ms, 24 % err | nivel 40: 96 % err
  ```
- **Causa raíz (confirmada):** la transacción abre la conexión al entrar a `login()` y la retiene mientras Argon2
  ocupa la CPU (~50–100 ms por hash con 0,7 CPU). Cuando llegan más logins de los que la CPU puede hashear, se
  forma una cola y cada hilo que espera CPU **tiene tomada una de las 10 conexiones**. Las demás peticiones,
  catálogo incluido, esperan 30 s por una conexión y fallan. Además no hay un tope de hashes simultáneos, y cada
  uno reserva 19 MiB de heap. El límite por IP sí funciona, pero no protege de muchas IPs.
- **Cómo arreglarlo:**
  1. Saca el hash de la transacción. `login()` sin `@Transactional`: busca el usuario, el lockout y el hash en una
     transacción corta de solo lectura, calcula `passwordEncoder.matches` **sin conexión tomada**, y registra el
     intento o crea la sesión en otra transacción corta (`TransactionTemplate` o métodos `@Transactional` en otro
     bean). Haz lo mismo en la reautenticación, el registro y los códigos de verificación.
  2. Pon un tope de hashes simultáneos: un `PasswordEncoder` decorador con un `Semaphore` (permisos ≈ núcleos,
     por ejemplo 2) y `tryAcquire(2, SECONDS)`. Si no hay permiso, responde **503 con `Retry-After`** (o 429)
     en vez de encolar sin límite. Así la memoria queda acotada a permisos × 19 MiB.
  3. Opcional, como ADR corto: un límite global de logins por minuto (no solo por IP) y una regla en Cloudflare
     para `/api/v1/security/auth/*`.
- **Criterio de hecho:** con `bash correr.sh estres estres-mezcla -e BOTNET=1 -e RPS_ESPERADO=20`, el **catálogo**
  se mantiene con p95 < 500 ms y 0 % de 5xx o timeouts en todos los escalones. El login puede responder 503/429
  rápido (< 2 s), pero nunca dejar peticiones de 30 s. La memoria de la API se queda por debajo de 1,2 GiB. Agrega
  una prueba de integración que dispare N logins concurrentes con el pool en 2 y verifique que un GET del
  catálogo responde en < 1 s.
- **Esfuerzo estimado:** M

## [F-02] La API no tiene restart policy ni healthcheck — ALTO

- **Qué falló:** después de `docker kill` (simula un crash o un OOM), la API se quedó `exited`, con
  `restarts=0` y `policy=no`, y 100 % de errores hasta que alguien la arrancó a mano. Ya arrancada tarda 27 s.
- **Cómo se provocó:** `bash caos.sh api-crash`.
- **Dónde:** `infra/compose.loadtest.yaml:42` (servicio `api`) e `infra/compose.yaml` (ningún servicio tiene
  `restart:`). El compose de producción todavía no existe: este hallazgo es para que nazca bien.
- **Evidencia:** `09:45:59 estado tras 45 s: exited restarts=0 policy=no` (`resultados/caos-api-crash.log`).
- **Causa raíz (confirmada):** falta `restart:` en Compose, y la imagen no tiene `HEALTHCHECK`.
- **Cómo arreglarlo:** en el compose de producción y QA (y en el de carga, para poder probarlo), pon
  `restart: unless-stopped` en `api`, `realtime`, `worker` y `postgres`, con un
  `healthcheck: { test: ["CMD", "curl", "-fs", "http://localhost:8080/actuator/health/liveness"], interval: 10s,
  timeout: 3s, retries: 3, start_period: 60s }`. Si la imagen JRE no trae `curl`, usa `wget` o un chequeo con
  `java`. Documenta la decisión en `10-devops/environments.md`.
- **Criterio de hecho:** `bash caos.sh api-crash`, quitando antes el `docker start` manual del script, se
  recupera solo en menos de 60 s.
- **Esfuerzo estimado:** S

## [F-03] El registro falla con 500 si el correo falla, y puede colgarse sin timeout SMTP — ALTO

- **Qué falló:** un `POST /api/v1/security/auth/register` válido respondió **500** en 0,7 s porque el SMTP no
  estaba disponible. Los 20 registros simultáneos también dieron 500. El log muestra `timeout -1`: no hay timeout
  SMTP, así que si el servidor de correo acepta la conexión y no responde, el hilo y **la conexión de BD** quedan
  tomados indefinidamente. Esa segunda parte es probable: no se pudo inyectar un SMTP colgado.
- **Cómo se provocó:** `abuso.sh`, caso `register-valido-1` (el ambiente de carga no tiene Mailpit).
- **Dónde:** `backend/src/main/java/co/distrialdana/security/service/RegistrationService.java:130` (y `:165` al
  reenviar), dentro de `@Transactional`. El envío síncrono está en
  `backend/src/main/java/co/distrialdana/security/mail/MailAccountEmailSender.java:103`. En
  `backend/src/main/resources/application.yaml:24` (`spring.mail`) faltan los timeouts. Seguramente pasa lo mismo
  con el cambio de contraseña y de correo, que usan el mismo sender.
- **Evidencia:**
  ```
  [register-valido-1] -> 500 0.745035s | {"status":500,"error":"Internal Server Error","path":"/api/v1/security/auth/register"}
  MailConnectException: Couldn't connect to host, port: localhost, 1025; timeout -1;
  ```
- **Causa raíz (confirmada para el 500, probable para el cuelgue):** el correo es parte de la transacción. Si
  falla, se deshace el registro y la excepción sube como 500. Además, JavaMail sin
  `mail.smtp.connectiontimeout/timeout/writetimeout` espera para siempre.
- **Cómo arreglarlo:**
  1. Ya: agrega en `application.yaml`
     `spring.mail.properties.mail.smtp.connectiontimeout: 5000`, `mail.smtp.timeout: 5000` y
     `mail.smtp.writetimeout: 5000`.
  2. De fondo: que el correo salga **después del commit y fuera de la petición**, con el Outbox de Modulith que ya
     existe (ADR-002). Publica un evento, por ejemplo `ActivationCodeIssued`, y que un `@ApplicationModuleListener`
     (en el worker) envíe el correo y reintente. Si esto cambia el ADR o el flujo del registro, proponlo primero
     como ADR corto y actualiza `distrialdana-docs`.
- **Criterio de hecho:** con el SMTP apagado, el registro válido responde 201/202 y el correo queda pendiente en
  `platform.event_publication`. Con un SMTP que no responde (por ejemplo `nc -l 1025` sin contestar), ninguna
  petición pasa de 6 s. Vuelve a correr la carrera de `abuso.sh` (20 registros con el mismo correo): exactamente
  un 201/202 y 19 respuestas 409 o el mismo 202 silencioso, y una sola fila en `security.app_user`.
- **Esfuerzo estimado:** M

## [F-04] Con la BD caída, cada petición espera 30 s y termina en 500 — MEDIO

- **Qué falló:** durante 60 s sin Postgres, las peticiones se colgaron 30 s y terminaron en timeout del cliente o
  en 500, nunca en un 503 rápido. El readiness siguió en `{"status":"UP"}`. Al volver la BD se recuperó en 8 s,
  y eso está bien.
- **Cómo se provocó:** `bash caos.sh bd-caida`.
- **Dónde:** `backend/src/main/resources/application.yaml:7` (`spring.datasource` sin `hikari.connection-timeout`,
  que vale 30.000 ms por defecto) y
  `backend/src/main/java/co/distrialdana/platform/web/ApiExceptionHandler.java`, que no maneja
  `CannotCreateTransactionException` ni `DataAccessResourceFailureException`.
- **Evidencia:**
  ```
  195 × CannotCreateTransactionException: Could not open JPA EntityManager for transaction
  HikariPool-1 - Connection is not available, request timed out after 30000ms (total=0, active=0, ...)
  minuto con la BD caída: p50 30000 ms, 91,6 % sin respuesta; readiness=200 todo el tiempo
  ```
- **Causa raíz (confirmada):** un timeout de pool largo y la falta de mapeo de la falla de conexión a 503.
- **Cómo arreglarlo:** pon `spring.datasource.hikari.connection-timeout: 3000` (y revisa `maximum-pool-size`
  junto con F-01). En `ApiExceptionHandler`, maneja `CannotCreateTransactionException`,
  `DataAccessResourceFailureException` y `SQLTransientConnectionException` como **503** Problem Details
  (`code: service_unavailable`) con `Retry-After: 5`. Decide en un ADR corto si el grupo `readiness` debe incluir
  `db`. Puede ser razonable que no, para no reiniciar por una dependencia compartida, pero hay que dejarlo
  escrito.
- **Criterio de hecho:** con `bash caos.sh bd-caida`, durante la caída el catálogo responde 503 en menos de 4 s
  (ninguna petición de 30 s) y se recupera en menos de 15 s. Agrega una prueba que simule la falla de conexión y
  espere 503.
- **Esfuerzo estimado:** S

## [F-05] Métricas OTLP sin destino: un ERROR por minuto y nada de métricas — BAJO

- **Qué falló:** cada minuto sale `Failed to export 107 metrics ... java.net.ConnectException` con su stack
  trace. Mientras tanto no había forma de ver el pool (`hikaricp.connections.pending`) sin leer logs.
- **Dónde:** `backend/pom.xml:37` (`spring-boot-starter-opentelemetry`, que también activa la exportación de
  métricas a `localhost:4318`) y `backend/src/main/resources/application.yaml:95-114`, que solo configura las
  trazas.
- **Cómo arreglarlo:** `management.otlp.metrics.export.enabled: ${DISTRIALDANA_METRICS_EXPORT_ENABLED:false}`,
  con la URL `management.otlp.metrics.export.url` apuntando a Alloy en QA y producción. Así, con Alloy, se ven
  Hikari, la JVM y `http.server.requests`. Actualiza `13-operations/observability.md`.
- **Criterio de hecho:** sin Alloy, el log de 5 min de la API no tiene `HttpExporter` ni `ConnectException`. Con
  el perfil `observability`, Alloy recibe `hikaricp_connections_active`.
- **Esfuerzo estimado:** S

## [F-06] Los errores de tipo en parámetros dicen "el cuerpo no es JSON válido" — BAJO

- **Qué falló:** `?size=abc`, `?lineId=abc`, `?page=99999999999` y `/products/no-es-uuid` responden 400 con
  `"Revisa que el cuerpo sea un JSON válido, en UTF-8."`, y esas peticiones son GET sin cuerpo.
- **Dónde:** `backend/src/main/java/co/distrialdana/platform/web/ApiExceptionHandler.java:112`: el
  `StandardProblem` genérico de 400 se usa para todo.
- **Cómo arreglarlo:** sobreescribe `handleTypeMismatch` y maneja `MethodArgumentTypeMismatchException`, que
  respondan `code: invalid_parameter` con el nombre del parámetro, por ejemplo "El parámetro size no es válido".
  Si cambia el contrato de errores, actualiza `07-api`.
- **Criterio de hecho:** `GET /api/v1/catalog/products?size=abc` → 400 `invalid_parameter` que menciona `size`.
  Agrega una prueba de controlador.
- **Esfuerzo estimado:** S

## [F-07] `@Size` sin mensaje responde en inglés — BAJO

- **Qué falló:** con una contraseña de 1 MB en el login, la respuesta dice `"size must be between 0 and 128"`.
- **Dónde:** `backend/src/main/java/co/distrialdana/security/web/LoginRequest.java:7-8`. Busca otros `@Size` sin
  `message` con `grep -rn '@Size(max = [0-9]*)' backend/src/main/java`.
- **Cómo arreglarlo:** agrega `message = "..."` en español, o un `ValidationMessages_es.properties` con
  `Locale` por defecto en español.
- **Criterio de hecho:** el mismo caso de `abuso.sh` (`login-clave-1MB`) responde con un mensaje en español.
- **Esfuerzo estimado:** S

## [F-08] `%2F` en la ruta devuelve la página HTML de Tomcat — BAJO

- **Qué falló:** `GET /api/v1/catalog/product-pages/..%2F..%2Fetc%2Fpasswd` → 400 con la página HTML de error
  de Tomcat. No se filtra la versión ni se sale de la ruta, pero rompe el contrato de Problem Details.
- **Dónde:** Tomcat embebido sin configurar (`backend/src/main/resources/application.yaml:88`, sección
  `server`). Tomcat rechaza `%2F` antes de llegar a Spring.
- **Cómo arreglarlo:** un `WebServerFactoryCustomizer<TomcatServletWebServerFactory>` que configure el
  `ErrorReportValve` con `showReport=false` y `showServerInfo=false`, o una página de error JSON mínima. Otra
  opción es dejar que Caddy lo rechace primero y documentarlo.
- **Criterio de hecho:** esa ruta responde sin HTML de Tomcat; mejor si es `application/problem+json`.
- **Esfuerzo estimado:** S

---

## Orden sugerido
1. **F-01** (bloquea producción: un ataque barato tumba todo), **F-02** (cualquier caída se vuelve permanente) y
   **F-03** (los clientes no se pueden registrar si el correo falla).
2. **F-04** (falla rápida y clara cuando la BD no está).
3. **F-05**, **F-06**, **F-07** y **F-08** (observabilidad y pulido del contrato de errores).

## Cómo volver a verificar todo
Desde la raíz del monorepo (Git Bash):

```bash
docker compose --env-file .env -p distrialdana-loadtest -f infra/compose.yaml -f infra/compose.loadtest.yaml up -d --build api
cd pruebas-ruptura/2026-12-11
export MSYS_NO_PATHCONV=1
# Línea base
docker run --rm --network distrialdana-loadtest_default -v "C:/dev-kriztoff/distrialdana/pruebas-ruptura/2026-12-11:/work" -e PERFIL=smoke grafana/k6:2.4.0 run /work/k6-ruptura.js
# F-01
bash correr.sh login login-botnet -e BOTNET=1
bash correr.sh estres estres-mezcla -e BOTNET=1 -e RPS_ESPERADO=20
# F-03, F-06, F-07, F-08
docker run --rm --network distrialdana-loadtest_default -v "C:/dev-kriztoff/distrialdana/pruebas-ruptura/2026-12-11:/work" --entrypoint sh curlimages/curl:8.23.0 /work/abuso.sh
# F-04 y F-02
bash caos.sh bd-caida
bash caos.sh api-crash
# Apagar sin borrar datos
cd ../.. && docker compose --env-file .env -p distrialdana-loadtest -f infra/compose.yaml -f infra/compose.loadtest.yaml stop
```

Los resultados quedan en `pruebas-ruptura/2026-12-11/resultados/`: `k6-*.json`, `serie-*.csv.gz`, `stats-*.csv`,
`api-log-*.txt` y `caos-*.log`.
