// Un servidor falso para las pruebas de pantallas: responde la sesión y cada prueba agrega sus rutas.
import type { SecuritySchemas } from "@distrialdana/api-client";
import { renderRouter } from "expo-router/testing-library";
import * as SecureStore from "expo-secure-store";

type Me = SecuritySchemas["Me"];
type Handler = (request: Request) => Response | Promise<Response> | undefined;

export const json = (status: number, body: unknown) =>
  new Response(status === 204 ? null : JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

export const advisor: Me = {
  userId: "0190a000-0000-7000-8000-0000000000a1",
  email: "asesor@example.com",
  emailVerified: true,
  userType: "internal",
  firstName: "Pedro",
  lastName: "Ruiz",
  documentType: null,
  documentNumber: null,
  phone: null,
  roles: ["sales_advisor"],
  hasPassword: true,
  pendingPolicies: [],
};

export const merchandiser: Me = { ...advisor, firstName: "Marta", roles: ["merchandiser"] };
export const customer: Me = { ...advisor, firstName: "Laura", userType: "customer", roles: ["customer"] };

/**
 * Cambia el fetch global por el servidor falso. Con {@code signedIn}, deja un token guardado en el dispositivo y la
 * renovación responde con la sesión de {@code me}.
 */
export async function serve(handler: Handler = () => undefined, { signedIn = true, me = advisor }: { signedIn?: boolean; me?: Me } = {}) {
  const calls: Request[] = [];
  if (signedIn) {
    await SecureStore.setItemAsync("refreshToken", "guardado");
  }
  globalThis.fetch = jest.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const request = new Request(input, init);
    calls.push(request.clone());
    const own = await handler(request);
    if (own) return own;
    const path = new URL(request.url).pathname;
    if (path.endsWith("/auth/refresh")) {
      return signedIn
        ? json(200, { accessToken: "token", expiresIn: 900, refreshToken: "rotado" })
        : json(401, { code: "invalid_refresh_token", status: 401, title: "La sesión terminó" });
    }
    if (path.endsWith("/auth/logout")) return json(204, null);
    if (path.endsWith("/security/me")) return json(200, me);
    return json(404, { code: "not_found", status: 404, title: "No está" });
  }) as typeof fetch;
  return calls;
}

/** Ruta de una petición, sin el origen. */
export const pathOf = (request: Request) => new URL(request.url).pathname;

/** La app completa (las rutas reales de src/app) en una URL. */
export function renderApp(initialUrl: string) {
  return renderRouter({ appDir: "src/app", overrides: {} }, { initialUrl });
}
