# Distrialdana

Código de la plataforma Distrialdana (fase 2): backend y web en un solo repositorio. La app de campo vendrá aquí mismo.

El diseño (contexto, requisitos, arquitectura, modelos de datos y contratos de la API) está en [distrialdana-docs](https://github.com/lozano2303/distrialdana-docs). Si el código cambia una regla del negocio, un contrato o el modelo de datos, el documento cambia en el mismo trabajo.

> **Estado:** en construcción, sin publicar. El backend tiene Security, Ubicaciones, Archivos, Avisos, Tiempo real y Catálogo (público y administración); la web tiene el sitio, el catálogo, la cuenta, el panel (usuarios, auditoría, agencias y catálogo) y la campana con el aviso al instante. Faltan clientes, la importación del ERP, cotizaciones y lo demás del roadmap, y la app de campo todavía no existe.

---

## Piezas

| Carpeta | Qué es | Tecnología |
|---------|--------|------------|
| `backend/` | API, tiempo real y worker: un solo código que corre como uno de los tres procesos según su perfil | Java 25 LTS, Spring Boot 4, Maven (`mvnw`) |
| `web/` | Sitio público, web del cliente y panel interno | React + Vite |
| `app/` | App de campo para asesores y mercaderistas: el catálogo sin precios (ADR-013) | Expo (React Native) |
| `packages/` | Código compartido: el cliente de la API (`api-client`) y los colores de la marca (`tokens`) | TypeScript |
| `infra/` | Docker Compose de local y de pruebas de carga. El de producción y el Caddyfile todavía no existen | |
| `load-tests/` | Pruebas de carga | k6 |

La app ya tiene ingresar, la restricción por rol, Cuenta y el catálogo con internet. El catálogo sin internet (ADR-009) llega con las Descargas.

La base de datos es PostgreSQL 18 y sus migraciones se manejan con Flyway, en `backend/src/main/resources/db/`.

---

## Levantarlo en local

Requisitos: Git, Docker Desktop, JDK 25 (Temurin), Node.js 26 LTS y pnpm.

Los pasos completos están en [local-setup.md](https://github.com/lozano2303/distrialdana-docs/blob/main/10-devops/local-setup.md). La web, en corto:

```bash
pnpm install
pnpm dev          # http://localhost:5173; manda /api a la API (8080) y /ws al tiempo real (8090)
pnpm test         # incluye los contrastes de los colores de la marca
pnpm api:generate # regenera los tipos de la API desde ../distrialdana-docs/07-api/contracts
```

La app de campo, en corto (con su `.env` a partir de `app/.env.example`):

```bash
pnpm --filter app exec expo start   # Expo Go o un emulador de Android
pnpm --filter app test              # jest-expo
```

Los colores salen del manual de marca y viven en `packages/tokens/src/tokens.json`. Si cambian, se regenera `tokens.css` con `pnpm --filter @distrialdana/tokens build`.

---

## Cómo se trabaja

- `main` siempre está lista para salir y solo recibe cambios por pull request.
- Una rama corta por cambio: `feat/…`, `fix/…` o `chore/…`. Si es una historia de usuario, la rama empieza por su código, por ejemplo `feat/HU-QUO-001-carrito`.
- Commits con [Conventional Commits](https://www.conventionalcommits.org/es/v1.0.0/), en inglés. El scope es el módulo o la pieza, por ejemplo `feat(quotes): add cart reservation`.
- Las versiones son tags `vX.Y.Z` sobre `main`.

El detalle está en [git-conventions.md](https://github.com/lozano2303/distrialdana-docs/blob/main/00-governance/git-conventions.md#repositorio-del-código).

---

## Datos

Este repositorio nunca guarda datos reales de la empresa ni secretos. Los datos de prueba son ficticios y van en `backend/src/main/resources/db/seed/`. Las variables de entorno se documentan en `.env.example`, con valores que solo sirven en local.
