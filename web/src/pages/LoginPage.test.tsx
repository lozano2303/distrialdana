import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { routes } from "../router";
import { SessionProvider } from "../session/SessionProvider";

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

function renderAt(path: string) {
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  render(
    <QueryClientProvider client={new QueryClient()}>
      <SessionProvider>
        <RouterProvider router={router} />
      </SessionProvider>
    </QueryClientProvider>,
  );
  return router;
}

describe("Ingresar", () => {
  beforeEach(() => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = input instanceof Request ? input.url : String(input);
        if (url.endsWith("/auth/refresh")) return json(401, { code: "invalid_refresh_token", status: 401, title: "Sin sesión" });
        if (url.endsWith("/auth/login")) {
          return json(401, { code: "invalid_credentials", status: 401, title: "Correo o contraseña incorrectos", detail: "Revisa los datos." });
        }
        return json(404, {});
      }),
    );
  });

  afterEach(() => vi.unstubAllGlobals());

  it("pide los dos campos antes de llamar a la API", async () => {
    renderAt("/ingresar");
    await userEvent.click(await screen.findByRole("button", { name: "Ingresar" }));

    expect(await screen.findByText("Escribe tu correo.")).toBeInTheDocument();
    expect(screen.getByText("Escribe tu contraseña.")).toBeInTheDocument();
    expect(screen.getByLabelText("Correo")).toHaveAttribute("aria-invalid", "true");
  });

  it("muestra el error de la API cuando la contraseña no es", async () => {
    renderAt("/ingresar");
    await userEvent.type(await screen.findByLabelText("Correo"), "laura@example.com");
    await userEvent.type(screen.getByLabelText("Contraseña"), "no es esta");
    await userEvent.click(screen.getByRole("button", { name: "Ingresar" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Correo o contraseña incorrectos");
  });

  it("con la sesión ya abierta (por ejemplo, con Google) lleva a donde iba", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = input instanceof Request ? input.url : String(input);
        if (url.endsWith("/auth/refresh")) return json(200, { accessToken: "t", expiresIn: 900 });
        if (url.endsWith("/me")) {
          return json(200, { userId: "u1", email: "laura@example.com", emailVerified: true, userType: "customer", roles: ["customer"] });
        }
        return json(404, {});
      }),
    );
    const router = renderAt("/ingresar");
    await vi.waitFor(() => expect(router.state.location.pathname).toBe("/"));
  });

  it("una ruta que no existe muestra la página 404", async () => {
    renderAt("/no-existe");
    expect(await screen.findByRole("heading", { name: "No encontramos esta página" })).toBeInTheDocument();
  });
});
