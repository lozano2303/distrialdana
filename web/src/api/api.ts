import { createApi, isProblem, type Problem } from "@distrialdana/api-client";

import { authenticatedFetch, TokenStore } from "../session/tokenStore";

/** La única sesión de la página. */
export const tokens = new TokenStore();

/**
 * Un 5xx sin Problem Details (un error que el servidor no alcanzó a describir, o el proxy sin la API) se vuelve un
 * Problem: así la pantalla dice que falló el servidor y no que la persona está sin conexión.
 */
export function withServerProblems(doFetch: typeof fetch): typeof fetch {
  return async (input, init) => {
    const response = await doFetch(input, init);
    if (response.status < 500) return response;
    const body: unknown = await response
      .clone()
      .json()
      .catch(() => null);
    if (isProblem(body)) return response;
    const problem: Problem = {
      status: response.status,
      code: "server_error",
      title: "Algo falló de nuestro lado",
      detail: "No es tu conexión. Inténtalo de nuevo en un momento y, si sigue pasando, avísanos.",
    };
    return new Response(JSON.stringify(problem), {
      status: response.status,
      headers: { "Content-Type": "application/problem+json" },
    });
  };
}

/** Los clientes de la API, con el token y la renovación automática. */
export const api = createApi(window.location.origin, withServerProblems(authenticatedFetch(tokens)));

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
