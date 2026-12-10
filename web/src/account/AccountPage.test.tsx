import { focusManager } from "@tanstack/react-query";
import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

import { tokens } from "../api/api";
import { customer as me, json, renderAt, serve } from "../test/fakeServer";

// El tiempo real no hace falta aquí
vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

describe("Mi cuenta", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("sin sesión lleva a ingresar", async () => {
    serve(undefined, { signedIn: false });
    const router = renderAt("/cuenta/sesiones");

    expect(await screen.findByRole("heading", { name: "Ingresar" })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe("/ingresar");
  });

  it("al ingresar va al inicio, aunque viniera de otra sección", async () => {
    serve((request) => {
      if (request.url.endsWith("/auth/login")) return json(200, { accessToken: "token", expiresIn: 900 });
    }, { signedIn: false });
    const router = renderAt("/cuenta/sesiones");

    await userEvent.type(await screen.findByLabelText("Correo"), "laura@example.com");
    await userEvent.type(screen.getByLabelText("Contraseña"), "la de hoy");
    await userEvent.click(screen.getByRole("button", { name: "Ingresar" }));

    // Volver a la página anterior dejaba a la persona en el formulario (repaso de las pruebas E2E)
    expect(await screen.findByRole("heading", { name: "Hola, Laura" })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe("/");
  });

  it("Seguridad junta la contraseña, el correo y las sesiones; las rutas de antes llevan ahí", async () => {
    serve((request) => {
      if (request.url.endsWith("/me/sessions")) return json(200, { items: [] });
    });
    const router = renderAt("/cuenta/correo");

    expect(await screen.findByRole("heading", { name: "Sesiones abiertas" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Contraseña" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Correo" })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe("/cuenta/seguridad");
    // El menú queda con dos secciones (B3 de las pruebas E2E)
    const menu = screen.getByRole("navigation", { name: "Secciones de mi cuenta" });
    expect(within(menu).getByRole("link", { name: "Seguridad" })).toHaveAttribute("aria-current", "page");
    expect(within(menu).queryByRole("link", { name: "Contraseña" })).not.toBeInTheDocument();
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

  it("después de salir, volver a ingresar con contraseña saca del formulario", async () => {
    serve((request) => {
      if (request.url.endsWith("/auth/logout")) return json(204, null);
      if (request.url.endsWith("/auth/login")) return json(200, { accessToken: "token", expiresIn: 900 });
    });
    const router = renderAt("/cuenta/datos");
    await userEvent.click(await screen.findByRole("button", { name: "Cerrar sesión" }));
    await screen.findByText("Cerraste la sesión.");

    await userEvent.type(screen.getByLabelText("Correo"), "laura@example.com");
    await userEvent.type(screen.getByLabelText("Contraseña"), "la de hoy");
    await userEvent.click(screen.getByRole("button", { name: "Ingresar" }));

    // Antes se quedaba en el formulario: la marca de "saliendo" seguía en la página (pruebas E2E, repaso)
    await vi.waitFor(() => expect(router.state.location.pathname).toBe("/"));
  });

  it("si salir falla por la red, igual se puede volver a ingresar", async () => {
    let online = false;
    serve((request) => {
      // Sin red al salir (la API apagada, como en A.8); después vuelve
      if (request.url.endsWith("/auth/logout") && !online) throw new TypeError("Failed to fetch");
      if (request.url.endsWith("/auth/login")) return json(200, { accessToken: "token", expiresIn: 900 });
    });
    const router = renderAt("/cuenta/datos");
    await userEvent.click(await screen.findByRole("button", { name: "Cerrar sesión" }));
    await screen.findByText("Cerraste la sesión.");
    online = true;

    await userEvent.type(screen.getByLabelText("Correo"), "laura@example.com");
    await userEvent.type(screen.getByLabelText("Contraseña"), "la de hoy");
    await userEvent.click(screen.getByRole("button", { name: "Ingresar" }));

    await vi.waitFor(() => expect(router.state.location.pathname).toBe("/"));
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

  it("si otra pestaña guardó antes, al volver a esta no pisa el cambio: avisa", async () => {
    let version = 1;
    const calls = serve((request) => {
      const path = new URL(request.url).pathname;
      if (request.method === "PATCH") {
        return request.headers.get("If-Match") === `"v${version}"`
          ? json(200, me, { ETag: `"v${version + 1}"` })
          : json(412, { code: "precondition_failed", status: 412, title: "Cambió" });
      }
      if (path.endsWith("/security/me")) return json(200, me, { ETag: `"v${version}"` });
    });
    renderAt("/cuenta/datos");

    await userEvent.type(await screen.findByLabelText("Teléfono"), "3001234567");
    // La otra pestaña guarda; esta vuelve a tener el foco
    version = 2;
    focusManager.setFocused(false);
    focusManager.setFocused(true);
    await new Promise((resolve) => setTimeout(resolve, 50));
    focusManager.setFocused(undefined);
    await userEvent.click(screen.getByRole("button", { name: "Guardar los cambios" }));

    expect(await screen.findByText(/cambiaron en otro lado/)).toBeInTheDocument();
    expect(calls.find((request) => request.method === "PATCH")?.headers.get("If-Match")).toBe('"v1"');
  });

  it("pone en su campo la contraseña actual equivocada", async () => {
    serve((request) => {
      if (request.url.endsWith("/me/sessions")) return json(200, { items: [] });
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
      if (request.url.endsWith("/auth/reauthenticate")) return json(200, { reauthToken: "reauth-1", expiresIn: 120 });
      if (request.method === "DELETE") return json(204, null);
    });
    renderAt("/cuenta/sesiones");

    const current = (await screen.findByText("Este dispositivo")).closest("li")!;
    expect(within(current).queryByRole("button")).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Cerrar la sesión de Safari en iPhone" }));
    // Cerrar otra sesión pide la contraseña otra vez (ADR-006)
    await userEvent.type(within(await screen.findByRole("form", { name: "Confirmar la contraseña" })).getByLabelText("Tu contraseña"), "la de hoy");
    await userEvent.click(screen.getByRole("button", { name: "Confirmar y cerrar" }));

    expect(await screen.findByText("Cerramos esa sesión.")).toBeInTheDocument();
    const reauth = calls.find((request) => request.url.endsWith("/auth/reauthenticate"))!;
    expect(await reauth.json()).toEqual({ password: "la de hoy", purpose: "sessions" });
    const deleted = calls.find((request) => request.method === "DELETE")!;
    expect(deleted.url).toMatch(/\/me\/sessions\/0190a000-0000-7000-8000-00000000000b$/);
    expect(deleted.headers.get("X-Reauth-Token")).toBe("reauth-1");
  });

  it("con la contraseña equivocada no cierra nada y lo dice", async () => {
    const calls = serve((request) => {
      if (request.url.endsWith("/me/sessions")) return json(200, { items: TWO_SESSIONS });
      if (request.url.endsWith("/auth/reauthenticate")) {
        return json(422, { code: "invalid_current_password", status: 422, title: "La contraseña no es correcta" });
      }
    });
    renderAt("/cuenta/sesiones");

    await userEvent.click(await screen.findByRole("button", { name: "Cerrar todas las demás" }));
    await userEvent.click(screen.getByRole("button", { name: "Sí, cerrarlas" }));
    await userEvent.type(within(await screen.findByRole("form", { name: "Confirmar la contraseña" })).getByLabelText("Tu contraseña"), "otra");
    await userEvent.click(screen.getByRole("button", { name: "Confirmar y cerrar" }));

    expect(await screen.findByText("La contraseña no es correcta")).toBeInTheDocument();
    expect(calls.some((request) => request.url.endsWith("/revoke-all"))).toBe(false);
  });

  it("si falla la contraseña hasta bloquear la cuenta, cierra esta sesión y lo explica", async () => {
    serve((request) => {
      if (request.url.endsWith("/me/sessions")) return json(200, { items: TWO_SESSIONS });
      if (request.url.endsWith("/auth/reauthenticate")) {
        return json(401, { code: "session_closed", status: 401, title: "Cerramos esta sesión" });
      }
    });
    const router = renderAt("/cuenta/sesiones");

    await userEvent.click(await screen.findByRole("button", { name: "Cerrar todas las demás" }));
    await userEvent.click(screen.getByRole("button", { name: "Sí, cerrarlas" }));
    await userEvent.type(within(await screen.findByRole("form", { name: "Confirmar la contraseña" })).getByLabelText("Tu contraseña"), "otra");
    await userEvent.click(screen.getByRole("button", { name: "Confirmar y cerrar" }));

    // HU-SEC-004 CA6: el aviso es otro que el de "tu sesión se cerró"
    expect(await screen.findByText(/Escribiste mal la contraseña varias veces/)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe("/ingresar");
    expect(tokens.endReason).toBe("reauth_failed");
  });

  it("una cuenta que solo entra con Google cierra sin contraseña", async () => {
    const calls = serve(
      (request) => {
        if (request.url.endsWith("/me/sessions")) return json(200, { items: TWO_SESSIONS });
        if (request.method === "DELETE") return json(204, null);
      },
      { me: { ...me, hasPassword: false } },
    );
    renderAt("/cuenta/sesiones");

    await userEvent.click(await screen.findByRole("button", { name: "Cerrar la sesión de Safari en iPhone" }));

    expect(await screen.findByText("Cerramos esa sesión.")).toBeInTheDocument();
    expect(screen.queryByLabelText("Tu contraseña")).not.toBeInTheDocument();
    expect(calls.some((request) => request.method === "DELETE")).toBe(true);
  });

  it("si cierran esta sesión desde otro dispositivo, lleva a ingresar con el aviso", async () => {
    let open = true;
    serve((request) => {
      if (request.url.endsWith("/me/sessions")) return json(200, { items: TWO_SESSIONS });
      if (!open && request.url.endsWith("/auth/refresh")) {
        return json(401, { code: "invalid_refresh_token", status: 401, title: "Sin sesión" });
      }
    });
    const router = renderAt("/cuenta/sesiones");
    expect(await screen.findByText("Este dispositivo")).toBeInTheDocument();

    open = false;
    await tokens.refresh();

    expect(await screen.findByText("Tu sesión se cerró. Vuelve a ingresar.")).toBeInTheDocument();
    expect(router.state.location.pathname).toBe("/ingresar");
  });
});

const TWO_SESSIONS = [
  { sessionId: "0190a000-0000-7000-8000-00000000000a", device: "Chrome en Windows", createdAt: "2026-11-28T14:00:00Z", expiresAt: "2026-12-28T14:00:00Z", current: true },
  { sessionId: "0190a000-0000-7000-8000-00000000000b", device: "Safari en iPhone", createdAt: "2026-11-20T09:00:00Z", expiresAt: "2026-12-20T09:00:00Z", current: false },
];
