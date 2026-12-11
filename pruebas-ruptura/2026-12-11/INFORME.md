# Informe de ruptura — distrialdana — 2026-12-11

## Resumen
- **Objetivo probado:** API (perfil `api`) en el proyecto Docker aislado `distrialdana-loadtest`, con los límites del plan KVM 2: API con 0,7 CPU y 2 GB, Postgres con 0,5 CPU y 2,5 GB, Hikari por defecto con 10 conexiones. k6 llegó por la red interna (`http://api:8080`). La base local no se tocó.
- **Modo:** rápido · **Duración real:** ~80 min, de 08:40 a 10:00. Se pasó del estimado por una corrida extra de login (ver más abajo).
- **Punto de quiebre:** **~12 logins/s desde IPs distintas**. Cede primero la CPU de la API, que calcula Argon2, y por eso se agota el pool de Hikari (`active=10, waiting=189`). Con el pool agotado **cae todo, el catálogo incluido**. En la mezcla (85 % catálogo + 15 % login) el quiebre está en ~50 req/s totales, cuando el catálogo solo, según campañas anteriores, aguanta ~277 req/s con p95 de 13 ms.
- **Hallazgos:** 1 crítico · 2 altos · 1 medio · 4 bajos.
- **Veredicto:** el catálogo es sólido y la API se recupera sola de casi todo. Pero hoy un ataque barato y distribuido contra el login tumba la plataforma completa, y si la API muere nadie la levanta.

## Línea base (smoke, 2 usuarios, 1 min)
| Endpoint | p50 | p95 | p99 | errores |
|---|---|---|---|---|
| Catálogo (lines, showcase, partners, products, q, product-pages, legal-documents) | 11 ms | 24 ms | 31 ms | 0 % |
| POST /security/auth/login (correo inexistente; igual calcula Argon2) | 55 ms | 293 ms | 567 ms | 0 % |
| **Smoke final** (después del caos): catálogo / login | 4 / 60 ms | 15 / 205 ms | 16 / 237 ms | 0 % |

## Carga por niveles

### A. Solo login, desde una sola IP (`resultados/k6-login.json`)
De 2 a 40 req/s: 9.273 de 9.279 peticiones recibieron **429** antes de calcular el hash, con p95 de 13 ms y la CPU de la API por debajo del 25 %. **El límite por IP del login funciona.** Vive en `login_attempt`, así que no depende del flag `DISTRIALDANA_RATELIMIT_ENABLED`.

### B. Solo login con una IP distinta por petición (botnet, `-e BOTNET=1`, `resultados/k6-login-botnet.json`)
| Nivel (objetivo) | req/s logradas | p50 | p95 | p99 | errores | CPU API (máx 70 %) | CPU BD | pool BD |
|---|---|---|---|---|---|---|---|---|
| 2 | 1,9 | 40 ms | 63 ms | 825 ms | 0 % | ~7 % | <6 % | sano |
| 5 | 4,8 | 34 ms | 42 ms | 48 ms | 0 % | ~13 % | <6 % | sano |
| 10 | 9,6 | 33 ms | 39 ms | 45 ms | 0 % | ~28 % | <6 % | sano |
| 20 | 12,1 | 11,6 s | 30 s | 30 s | **24 %** | **~68 % (techo)** | ~2 % | agotado (waiting≈189) |
| 40 | 18,8 | 30 s | 30 s | 30 s | **96 %** | ~68 % | ~2 % | agotado |
| vuelta a 2 | 0,5–7 | 30 s | 30 s | 30 s | 82–100 % | ~68 % | ~2 % | drenando la cola |

La memoria de la API subió de 0,6 a **1,71–1,78 GiB de 2 GiB** (cada hash reserva 19 MiB), cerca del OOM. Se recuperó sola ~1 min después de que paró la carga.

### C. Mezcla catálogo 85 % + login 15 % con botnet, escalones de 2 min (`resultados/k6-estres-mezcla.json`)
| Nivel (objetivo) | req/s logradas | catálogo p95 | login p95 | errores catálogo | errores login | CPU API | CPU BD |
|---|---|---|---|---|---|---|---|
| 20 | 18,4 | 12 ms | 44 ms | 0 % | 0 % | 2–19 % | 3–4 % |
| 40 | 38,3 | 11 ms | 42 ms | 0 % | 0 % | 11–23 % | 4–13 % |
| 80 | 51,8 (no alcanza) | **23 s** | 25 s | 0,8 % | 1,1 % | 28→70 % | 11–25 % |
| 160 | 52,1 | **30 s** | 30 s | **48 %** | 59 % | ~68 % | 10–20 % |
| 320 | 51,9 | 30 s | 30 s | **49 %** | 57 % | ~68 % | 7–26 % |
| vuelta a 20 | 37,3 | 30 s | 30 s | 34 % | 42 % | ~68 % | ~26 % |

k6 no llegó a los objetivos de 80 req/s en adelante: los usuarios virtuales quedaron bloqueados hasta 30 s esperando. La CPU de k6 nunca pasó del 14 %, así que el generador no fue el cuello. Postgres estuvo holgado todo el tiempo: **el cuello es la API**, por CPU de Argon2 más el pool retenido.

## Experimentos de caos (carga de fondo: 10 req/s)
| # | Falla inyectada | Hipótesis | ¿Se cumplió? | Detección | Recuperación |
|---|---|---|---|---|---|
| 1 | `docker stop` de Postgres por 60 s | 503 claros, sin cuelgues; reconecta sola | **Parcial.** Reconecta sola, pero cada petición se cuelga **30 s** y termina en timeout o 500 (`CannotCreateTransactionException`). Readiness siguió en `UP` | Ninguna: el readiness nunca cambió | **8 s** después de `docker start` |
| 2 | `docker kill` de la API (simula crash u OOM) | Vuelve sola por la restart policy | **No.** `policy=no`, `restarts=0`: muerta hasta intervención manual, con 100 % de errores | Inmediata (conexión rechazada) | Manual. Ya con `docker start`: arranque de 27 s, sana a los 33 s |
| 3 | `docker update --cpus 0.25` de la API por 2 min | Degrada, no muere | **Sí**, y sin degradación medible: p95 de 15–16 ms, igual que antes | — | 0 s |

## Entradas abusivas (fase 3, `resultados/abuso-2.txt`)
Bien defendidas, todas con 4xx en Problem Details y sin stack traces: JSON roto, `null`, 3.000 niveles de anidación, tipos malos, contraseña o nombre de 1 MB, falta de `X-Requested-With`, `Content-Type` texto, refresh basura o de 200 KB, JWT basura y `alg=none`, `size=100000` o negativo, `q` de 6.000 caracteres (tope de 80), comodines `%_\`, inyección SQL en `q`, `sort` raro, UUID malo o inexistente, slug inexistente, `includeInactive` sin sesión, documentos legales inexistentes, negativos o con overflow.
Fallaron: **un registro válido da 500** (F-03); los errores de tipo en *query params* dicen "el cuerpo no es JSON válido" (F-06); `@Size` sin mensaje responde en inglés (F-07); `%2F` en la ruta devuelve la página HTML de Tomcat (F-08).
El rollback del registro fallido quedó limpio: 0 usuarios a medias y 0 eventos pendientes en el outbox.

## Hallazgos (el detalle está en PROMPT-ARREGLOS.md)
| ID | Severidad | Qué | Dónde |
|---|---|---|---|
| F-01 | **CRÍTICO** | Un login distribuido de ~12/s agota el pool de BD (Argon2 corre dentro de `@Transactional`) y tumba también el catálogo; la memoria queda al 89 % | `backend/src/main/java/co/distrialdana/security/service/SessionService.java:115` (y `:122`, `:134`) |
| F-02 | ALTO | La API no tiene restart policy ni healthcheck en Compose: si muere, queda caída | `infra/compose.loadtest.yaml:42`, `infra/compose.yaml` (y el compose de producción, que aún no existe) |
| F-03 | ALTO | El registro envía el correo de forma síncrona dentro de la transacción y sin timeout SMTP (`timeout -1`): 500 si el correo falla, y un cuelgue con conexión tomada si el SMTP se queda colgado | `RegistrationService.java:130` y `:165`, `MailAccountEmailSender.java:103`, `application.yaml:24` |
| F-04 | MEDIO | Con la BD caída, cada petición espera 30 s (timeout por defecto de Hikari) y termina en 500 en vez de un 503 rápido; el readiness no lo refleja | `application.yaml:7` (datasource sin `hikari`), `platform/web/ApiExceptionHandler.java` |
| F-05 | BAJO | Las métricas OTLP se exportan a `localhost:4318` sin destino: un stack trace ERROR cada minuto y ninguna métrica útil (no se ve el pool en producción) | `backend/pom.xml:37`, `application.yaml:95-114` |
| F-06 | BAJO | Los errores de tipo en *query/path params* responden "Revisa que el cuerpo sea un JSON válido" | `platform/web/ApiExceptionHandler.java:112` |
| F-07 | BAJO | `@Size(max)` sin mensaje en el login: "size must be between 0 and 128" en inglés | `security/web/LoginRequest.java:7-8` |
| F-08 | BAJO | Una ruta con `%2F` recibe la página de error HTML de Tomcat en vez de Problem JSON | Tomcat embebido, sin configurar (`application.yaml:88`, sección `server`) |

## Lo que NO se pudo probar y por qué
- **Endpoints autenticados** (panel, catálogo admin, clientes, archivos, notificaciones, importación ERP, `/me`): no hay usuarios de prueba con contraseña sembrados, y en el ambiente de carga el registro falla por F-03, que no tiene Mailpit. Para la próxima: un usuario de prueba solo en la base de carga, o Mailpit en el proyecto aislado.
- **La carrera del registro doble** (20 POST simultáneos con el mismo correo): los 20 respondieron 500 por F-03, así que no se pudo evaluar la carrera. Existe el índice único `uq_app_user_email` y el `ApiExceptionHandler` mapea `DataIntegrityViolationException` a 409, así que lo esperado es que esté bien. Falta confirmarlo.
- **SMTP colgado** (no rechazado): el log confirma `timeout -1`, pero no se pudo inyectar un SMTP lento sin cambiar la configuración de la API. F-03 queda como **probable** en esa parte.
- **Latencia de BD con Toxiproxy y límite de memoria/OOM:** quedaron fuera del modo rápido.
- **Tiempo real (8090), worker y outbox:** no se levantan en el ambiente de carga. Kafka no existe en este proyecto.
- **Métricas de Hikari en vivo:** solo se expone `/actuator/health`; el estado del pool se leyó de los logs (`active/idle/waiting`).
- **El rate limit general por IP (300/min)** estuvo apagado a propósito, por diseño del ambiente de carga. El del login sí se probó y funciona.
