import { createApi, isProblem, type Problem } from "@distrialdana/api-client";

import { authenticatedFetch, TokenStore } from "../session/tokenStore";

/**
 * La API vista desde la tablet: la IP del equipo en la red local en desarrollo, el dominio en QA y producción
 * (10-devops/local-setup.md, release-app.md). Sin la variable, localhost, que solo sirve en las pruebas.
 */
export const API_URL = process.env.EXPO_PUBLIC_API_URL ?? "http://localhost:8080";

/** La única sesión de la app. */
export const tokens = new TokenStore(API_URL);

/** Los clientes de la API, con el token, los encabezados de la app y la renovación automática. */
export const api = createApi(API_URL, authenticatedFetch(tokens));

/** Lo que se le muestra a la persona cuando algo falla. */
export function problemOf(error: unknown): Problem {
  if (isProblem(error)) {
    return error;
  }
  return {
    status: 0,
    code: "network_error",
    title: "Sin conexión",
    detail: "No pudimos hablar con el servidor. Revisa tu internet e inténtalo de nuevo.",
  };
}

/** El texto de un error para la pantalla: la API ya lo manda en español (07-api/guidelines.md). */
export function messageOf(problem: Problem): string {
  return problem.detail ?? problem.title;
}
