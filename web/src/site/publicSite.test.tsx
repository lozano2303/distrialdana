import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { createMemoryRouter, matchRoutes, RouterProvider } from "react-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { whatsAppLink, showsWhatsApp } from "../layout/WhatsAppButton";
import { routes } from "../router";
import { SessionProvider } from "../session/SessionProvider";
import { agencies, company, companyNit, serviceChannels } from "./content";
import { publicRoutes } from "./seo";

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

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

beforeEach(() => {
  // Sin sesión. El catálogo y la cobertura responden vacío: aquí no importan sus datos
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL) => {
      const url = input instanceof Request ? input.url : String(input);
      if (url.includes("/catalog/") || url.includes("/locations/")) return json(200, { items: [] });
      return json(401, { code: "invalid_refresh_token", status: 401, title: "Sin sesión" });
    }),
  );
});

afterEach(() => vi.unstubAllGlobals());

describe("Mapas de Contacto (TD-027)", () => {
  it("no cargan Google hasta que la persona lo pide, y mientras tanto enlazan a Google Maps", async () => {
    renderAt("/contacto");
    await screen.findByRole("heading", { level: 1 });

    expect(document.querySelector("iframe")).toBeNull();
    const external = screen.getByRole("link", { name: /abrir en google maps/i });
    expect(external).toHaveAttribute("href", expect.stringContaining(encodeURIComponent(agencies[0]!.address)));
    expect(external).toHaveAttribute("target", "_blank");
  });

  it("al pedir el mapa se carga, y sigue cargado al cambiar de agencia", async () => {
    renderAt("/contacto");
    await screen.findByRole("heading", { level: 1 });

    await userEvent.click(screen.getByRole("button", { name: /ver mapa/i }));
    expect(screen.getByTitle(`Mapa de la sede de ${agencies[0]!.name}`)).toBeInTheDocument();

    await userEvent.click(screen.getByRole("tab", { name: new RegExp(agencies[1]!.name) }));
    expect(screen.getByTitle(`Mapa de la sede de ${agencies[1]!.name}`)).toBeInTheDocument();
  });
});

describe("Botón de WhatsApp", () => {
  it("sin número configurado no aparece", async () => {
    renderAt("/");
    await screen.findByRole("heading", { level: 1 });

    expect(screen.queryByRole("link", { name: /whatsapp/i })).not.toBeInTheDocument();
  });

  it("con número aparece y abre el chat con un saludo", async () => {
    vi.stubEnv("VITE_WHATSAPP_NUMBER", "573001234567");
    renderAt("/");
    await screen.findByRole("heading", { level: 1 });

    const link = screen.getByRole("link", { name: /whatsapp/i });
    expect(link.getAttribute("href")).toMatch(/^https:\/\/wa\.me\/573001234567\?text=/);
    expect(link).toHaveAttribute("target", "_blank");
  });

  it("solo va en la zona pública", () => {
    expect(showsWhatsApp("/")).toBe(true);
    expect(showsWhatsApp("/contacto")).toBe(true);
    expect(showsWhatsApp("/producto/galletas")).toBe(true);
    expect(showsWhatsApp("/panel")).toBe(false);
    expect(showsWhatsApp("/panel/catalogo")).toBe(false);
    expect(showsWhatsApp("/cuenta/datos")).toBe(false);
  });

  it("limpia el número: sin espacios, guiones ni +", () => {
    expect(whatsAppLink("+57 300 123-4567")).toMatch(/^https:\/\/wa\.me\/573001234567\?/);
    expect(whatsAppLink("")).toBeNull();
  });
});

describe("Aviso legal", () => {
  it("dice quién es el titular del sitio, cómo contactarlo y qué cookies usa", async () => {
    renderAt("/aviso-legal");

    expect(await screen.findByRole("heading", { level: 1, name: "Aviso legal" })).toBeInTheDocument();
    expect(screen.getAllByText(new RegExp(company.legalName.replace(/\./g, "\\."))).length).toBeGreaterThan(0);
    expect(screen.getAllByText(serviceChannels.email).length).toBeGreaterThan(0);
    expect(screen.getAllByText(companyNit).length).toBeGreaterThan(0);
    const cookies = screen.getByRole("table", { name: /cookies/i });
    expect(within(cookies).getByText(/renovación de la sesión/i)).toBeInTheDocument();
    expect(within(cookies).getByText(/mapas de google/i)).toBeInTheDocument();
    expect(document.title).toBe("Aviso legal | Distrialdana");
  });

  it("va en el pie, con las políticas", async () => {
    renderAt("/");
    await screen.findByRole("heading", { level: 1 });

    expect(within(screen.getByRole("contentinfo")).getByRole("link", { name: "Aviso legal" })).toHaveAttribute(
      "href",
      "/aviso-legal",
    );
  });
});

describe("Enlaces de las páginas públicas", () => {
  it.each(publicRoutes)("cada enlace interno de %s lleva a una página que existe", async (path) => {
    renderAt(path);
    await screen.findByRole("heading", { level: 1 });

    const hrefs = [...document.querySelectorAll<HTMLAnchorElement>('a[href^="/"]')].map((a) => a.getAttribute("href")!);
    expect(hrefs.length).toBeGreaterThan(0);
    const broken = hrefs.filter((href) => {
      const matched = matchRoutes(routes, href.split(/[?#]/)[0]!);
      return !matched || (matched.at(-1)!.route as { path?: string }).path === "*";
    });
    expect(broken).toEqual([]);
  });
});
