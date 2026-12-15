import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { vi } from "vitest";

import { routes } from "../router";
import { SessionProvider, type Me } from "../session/SessionProvider";

// Ayudas para las pruebas de pantallas con sesión: un servidor falso y la web completa en una ruta.
// Quien las use pone en su archivo: vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }))

export const json = (status: number, body: unknown, headers: Record<string, string> = {}) =>
  new Response(status === 204 ? null : JSON.stringify(body), { status, headers: { "Content-Type": "application/json", ...headers } });

export const customer: Me = {
  userId: "0190a000-0000-7000-8000-000000000001",
  email: "laura@example.com",
  emailVerified: true,
  userType: "customer",
  firstName: "Laura",
  lastName: "Gómez",
  documentType: null,
  documentNumber: null,
  phone: null,
  roles: ["customer"],
  hasPassword: true,
  pendingPolicies: [],
};

export const admin: Me = {
  ...customer,
  userId: "0190a000-0000-7000-8000-0000000000ad",
  email: "jefe@example.com",
  userType: "internal",
  firstName: "Ana",
  lastName: "Rojas",
  roles: ["admin"],
};

/** Una asesora comercial: en las pruebas de cotizaciones del panel, quien toma y pone precios. */
export const advisor: Me = {
  ...customer,
  userId: "0190a000-0000-7000-8000-0000000000a5",
  email: "asesora@example.com",
  userType: "internal",
  firstName: "Laura",
  lastName: "Ficticia",
  roles: ["sales_advisor"],
};

type Handler = (request: Request) => Response | Promise<Response | undefined> | undefined;

/** Un servidor falso: refresh y /me responden con la sesión de {@code me}; cada prueba agrega sus rutas. */
export function serve(handler: Handler = () => undefined, { signedIn = true, me = customer }: { signedIn?: boolean; me?: Me } = {}) {
  const calls: Request[] = [];
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const request = input instanceof Request ? input : new Request(new URL(String(input), window.location.origin), init);
      calls.push(request.clone());
      const own = await handler(request);
      if (own) return own;
      const path = new URL(request.url).pathname;
      if (path.endsWith("/auth/refresh")) {
        return signedIn ? json(200, { accessToken: "token", expiresIn: 900 }) : json(401, { code: "invalid_refresh_token", status: 401, title: "Sin sesión" });
      }
      if (path.endsWith("/security/me")) return json(200, me, { ETag: '"v1"' });
      if (path.endsWith("/unread-count")) return json(200, { count: 0 });
      return json(404, { code: "not_found", status: 404, title: "No está" });
    }),
  );
  return calls;
}

export function renderAt(path: string) {
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <SessionProvider>
        <RouterProvider router={router} />
      </SessionProvider>
    </QueryClientProvider>,
  );
  return router;
}
