# Distrialdana

Código de la plataforma Distrialdana (fase 2): backend, web y app de campo en un solo repositorio.

El diseño (contexto, requisitos, arquitectura, modelos de datos y contratos de la API) está en [distrialdana-docs](https://github.com/lozano2303/distrialdana-docs). Si el código cambia una regla del negocio, un contrato o el modelo de datos, el documento cambia en el mismo trabajo.

> **Estado:** en construcción. Por ahora solo existe este README.

---

## Piezas

| Carpeta | Qué es | Tecnología |
|---------|--------|------------|
| `backend/` | API, tiempo real y worker: un solo código que corre como uno de los tres procesos según su perfil | Java 25 LTS, Spring Boot 4, Maven (`mvnw`) |
| `web/` | Sitio público, web del cliente y panel interno | React + Vite |
| `app/` | App del personal de campo, con el catálogo sin internet | Expo (React Native) |
| `packages/` | Código compartido entre la web y la app, como el cliente de la API | TypeScript |
| `infra/` | Docker Compose y Caddy | |
| `load-tests/` | Pruebas de carga | k6 |

La base de datos es PostgreSQL 18 y sus migraciones se manejan con Flyway, en `backend/src/main/resources/db/`.

---

## Levantarlo en local

Requisitos: Git, Docker Desktop, JDK 25 (Temurin), Node.js 26 LTS y pnpm.

Los pasos completos están en [local-setup.md](https://github.com/lozano2303/distrialdana-docs/blob/main/10-devops/local-setup.md). Se pasan aquí cuando exista el código.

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
