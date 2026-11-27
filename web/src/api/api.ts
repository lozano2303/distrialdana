import { createApi, isProblem, type Problem } from "@distrialdana/api-client";

import { authenticatedFetch, TokenStore } from "../session/tokenStore";

/** La única sesión de la página. */
export const tokens = new TokenStore();

/** Los clientes de la API, con el token y la renovación automática. */
export const api = createApi(window.location.origin, authenticatedFetch(tokens));

/** Lo que se le muestra a la persona cuando algo falla. */
export function problemOf(error: unknown): Problem {
  if (isProblem(error)) {
    return error;
  }
  return {
    status: 0,
    code: "network_error",
    title: "No hay conexión",
    detail: "No pudimos hablar con el servidor. Revisa tu conexión e inténtalo de nuevo.",
  };
}
