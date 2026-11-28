import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { routes } from "../router";
import { SessionProvider } from "../session/SessionProvider";

// El tiempo real no hace falta aquí
vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

const json = (status: number, body: unknown, headers: Record<string, string> = {}) =>
  new Response(status === 204 ? null : JSON.stringify(body), { status, headers: { "Content-Type": "application/json", ...headers } });

const me = {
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

type Handler = (request: Request) => Response | Promise<Response> | undefined;

/** Un servidor falso: refresh y /me responden con sesión; cada prueba agrega sus rutas. */
function serve(handler: Handler = () => undefined, signedIn = true) {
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

function renderAt(path: string) {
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

describe("Mi cuenta", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("sin sesión lleva a ingresar y recuerda a dónde iba", async () => {
    serve(undefined, false);
    const router = renderAt("/cuenta/sesiones");

    expect(await screen.findByRole("heading", { name: "Ingresar" })).toBeInTheDocument();
    expect(router.state.location.state).toEqual({ from: "/cuenta/sesiones" });
  });

  it("al ingresar vuelve a la sección a la que iba", async () => {
    serve((request) => {
      if (request.url.endsWith("/auth/login")) return json(200, { accessToken: "token", expiresIn: 900 });
      if (request.url.endsWith("/me/sessions")) return json(200, { items: [] });
    }, false);
    const router = renderAt("/cuenta/sesiones");

    await userEvent.type(await screen.findByLabelText("Correo"), "laura@example.com");
    await userEvent.type(screen.getByLabelText("Contraseña"), "la de hoy");
    await userEvent.click(screen.getByRole("button", { name: "Ingresar" }));

    expect(await screen.findByRole("heading", { name: "Sesiones abiertas" })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe("/cuenta/sesiones");
  });

  it("el enlace de los avisos de seguridad lleva a las sesiones", async () => {
    serve((request) => {
      if (request.url.endsWith("/me/sessions")) return json(200, { items: [] });
    });
    const router = renderAt("/cuenta/seguridad");

    expect(await screen.findByRole("heading", { name: "Sesiones abiertas" })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe("/cuenta/sesiones");
  });

  it("al cerrar la sesión desde Mi cuenta llega a ingresar con el aviso", async () => {
    serve((request) => {
      if (request.url.endsWith("/auth/logout")) return json(204, null);
    });
    const router = renderAt("/cuenta/datos");

    await userEvent.click(await screen.findByRole("button", { name: "Cerrar sesión" }));

    expect(await screen.findByText("Cerraste la sesión.")).toBeInTheDocument();
    expect(router.state.location.pathname).toBe("/ingresar");
  });

  it("guarda mis datos con la versión que leyó", async () => {
    const calls = serve((request) => {
      if (request.method === "PATCH") return json(200, { ...me, phone: "3001234567" }, { ETag: '"v2"' });
    });
    renderAt("/cuenta");

    const phone = await screen.findByLabelText("Teléfono");
    await userEvent.type(phone, "3001234567");
    await userEvent.click(screen.getByRole("button", { name: "Guardar los cambios" }));

    expect(await screen.findByText("Guardamos tus datos.")).toBeInTheDocument();
    const patch = calls.find((request) => request.method === "PATCH");
    expect(patch?.headers.get("If-Match")).toBe('"v1"');
    expect(await patch?.json()).toMatchObject({ phone: "3001234567", documentType: "" });
  });

  it("si otro cambió los datos (412), avisa y recarga", async () => {
    serve((request) => {
      if (request.method === "PATCH") return json(412, { code: "precondition_failed", status: 412, title: "Cambió" });
    });
    renderAt("/cuenta/datos");

    await userEvent.type(await screen.findByLabelText("Teléfono"), "3001234567");
    await userEvent.click(screen.getByRole("button", { name: "Guardar los cambios" }));

    expect(await screen.findByText(/cambiaron en otro lado/)).toBeInTheDocument();
  });

  it("pone en su campo la contraseña actual equivocada", async () => {
    serve((request) => {
      if (request.url.endsWith("/me/password")) {
        return json(422, { code: "invalid_current_password", status: 422, title: "La contraseña no es correcta", detail: "Escribe la contraseña con la que entras hoy." });
      }
    });
    renderAt("/cuenta/contrasena");

    await userEvent.type(await screen.findByLabelText("Contraseña actual"), "no es esta");
    await userEvent.type(screen.getByLabelText("Contraseña nueva"), "una frase larga nueva");
    await userEvent.type(screen.getByLabelText("Repite la contraseña nueva"), "una frase larga nueva");
    await userEvent.click(screen.getByRole("button", { name: "Cambiar la contraseña" }));

    expect(await screen.findByText("Escribe la contraseña con la que entras hoy.")).toBeInTheDocument();
    expect(screen.getByLabelText("Contraseña actual")).toHaveAttribute("aria-invalid", "true");
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("pide que las dos contraseñas nuevas coincidan", async () => {
    const calls = serve();
    renderAt("/cuenta/contrasena");

    await userEvent.type(await screen.findByLabelText("Contraseña actual"), "la de hoy");
    await userEvent.type(screen.getByLabelText("Contraseña nueva"), "una frase larga nueva");
    await userEvent.type(screen.getByLabelText("Repite la contraseña nueva"), "otra frase distinta");
    await userEvent.click(screen.getByRole("button", { name: "Cambiar la contraseña" }));

    expect(await screen.findByText("Las dos contraseñas no coinciden.")).toBeInTheDocument();
    expect(calls.some((request) => request.url.endsWith("/me/password"))).toBe(false);
  });

  it("cambia el correo en dos pasos", async () => {
    serve((request) => {
      if (request.url.endsWith("/me/email")) return json(202, {});
      if (request.url.endsWith("/me/email/confirm")) return json(204, null);
    });
    renderAt("/cuenta/correo");

    await userEvent.type(await screen.findByLabelText("Correo nuevo"), "nuevo@example.com");
    await userEvent.type(screen.getByLabelText("Tu contraseña"), "la de hoy");
    await userEvent.click(screen.getByRole("button", { name: "Enviar el código" }));

    await userEvent.type(await screen.findByLabelText("Código"), "123456");
    await userEvent.click(screen.getByRole("button", { name: "Confirmar el correo" }));

    expect(await screen.findByText(/tu correo ahora es nuevo@example.com/)).toBeInTheDocument();
  });

  it("quien entra con Google no ve el formulario de contraseña", async () => {
    serve((request) => {
      if (new URL(request.url).pathname.endsWith("/security/me")) return json(200, { ...me, hasPassword: false }, { ETag: '"v1"' });
    });
    renderAt("/cuenta/contrasena");

    expect(await screen.findByText(/Entras con Google/)).toBeInTheDocument();
    expect(screen.queryByLabelText("Contraseña actual")).not.toBeInTheDocument();
  });

  it("lista las sesiones y solo deja cerrar las de otros dispositivos", async () => {
    const calls = serve((request) => {
      if (request.url.endsWith("/me/sessions")) {
        return json(200, {
          items: [
            { sessionId: "0190a000-0000-7000-8000-00000000000a", device: "Chrome en Windows", approximateIp: "181.50.12.x", createdAt: "2026-11-28T14:00:00Z", expiresAt: "2026-12-28T14:00:00Z", current: true },
            { sessionId: "0190a000-0000-7000-8000-00000000000b", device: "Safari en iPhone", createdAt: "2026-11-20T09:00:00Z", expiresAt: "2026-12-20T09:00:00Z", current: false },
          ],
        });
      }
      if (request.method === "DELETE") return json(204, null);
    });
    renderAt("/cuenta/sesiones");

    const current = (await screen.findByText("Este dispositivo")).closest("li")!;
    expect(within(current).queryByRole("button")).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Cerrar la sesión de Safari en iPhone" }));

    expect(await screen.findByText("Cerramos esa sesión.")).toBeInTheDocument();
    expect(calls.some((request) => request.method === "DELETE" && request.url.endsWith("/me/sessions/0190a000-0000-7000-8000-00000000000b"))).toBe(true);
  });
});
