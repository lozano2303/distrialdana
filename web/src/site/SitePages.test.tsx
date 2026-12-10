import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { routes } from "../router";
import { SessionProvider } from "../session/SessionProvider";
import { agencies } from "./content";
import { publicPolicies } from "./policies";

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

describe("Páginas de la empresa", () => {
  beforeEach(() => {
    // Sin sesión: las páginas públicas no llaman a la API
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => json(401, { code: "invalid_refresh_token", status: 401, title: "Sin sesión" })),
    );
  });

  afterEach(() => vi.unstubAllGlobals());

  it("el inicio muestra las cifras, las líneas y lleva a Nosotros", async () => {
    const router = renderAt("/");

    expect(await screen.findByRole("region", { name: "Distrialdana en cifras" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 2, name: "Nuestras líneas" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 3, name: "Confitería" })).toBeInTheDocument();

    await userEvent.click(screen.getByRole("link", { name: "Conoce más de nosotros" }));
    expect(router.state.location.pathname).toBe("/nosotros");
  });

  it("el inicio muestra los aliados del catálogo y cada línea lleva a su catálogo", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = input instanceof Request ? input.url : String(input);
        if (url.includes("/catalog/lines/showcase")) {
          const item = (n: number) => ({ slug: `producto-${n}`, name: `Producto ${n}`, partnerName: "Aliado de Prueba", imageUrl: `https://cdn.example/${n}.webp` });
          return json(200, { items: [{ lineId: 1, code: "confectionery", items: [item(1), item(2)] }, { lineId: 3, code: "cleaning", items: [] }] });
        }
        if (url.includes("/catalog/partners")) {
          return json(200, { items: [{ partnerId: 7, lineId: 1, name: "Aliado de Prueba", logoUrl: null, brands: [{ brandId: 1, name: "Marca Uno" }] }] });
        }
        if (url.includes("/catalog/lines")) {
          return json(200, { items: [{ lineId: 1, code: "confectionery", name: "Confitería", categories: [] }] });
        }
        return json(401, { code: "invalid_refresh_token", status: 401, title: "Sin sesión" });
      }),
    );
    const router = renderAt("/");

    expect(await screen.findByRole("heading", { level: 2, name: "Aliados estratégicos" })).toBeInTheDocument();
    // El pie repite aliados y líneas: se busca en el contenido de la página
    const main = within(screen.getByRole("main"));
    expect(await main.findByRole("link", { name: /Aliado de Prueba/ })).toHaveAttribute("href", "/aliados/7");

    // La tarjeta de la línea lleva la tira con imágenes de sus productos (E4); sin imágenes, el ícono
    const confiteria = main.getByRole("link", { name: /^Línea Confitería/ });
    await vi.waitFor(() => expect(confiteria.querySelector("[aria-hidden='true'] img[src='https://cdn.example/2.webp']")).not.toBeNull());
    expect(main.getByRole("link", { name: /^Línea Aseo/ }).querySelector("img")).toBeNull();

    await userEvent.click(main.getByRole("link", { name: /Comida/ }));
    expect(router.state.location.pathname).toBe("/catalogo/comida");
  });

  it("el pie lleva a los aliados, las líneas, las políticas y las sedes", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = input instanceof Request ? input.url : String(input);
        if (url.includes("/catalog/partners")) {
          return json(200, { items: [{ partnerId: 7, lineId: 1, name: "Aliado de Prueba", logoUrl: null, brands: [] }] });
        }
        return json(401, { code: "invalid_refresh_token", status: 401, title: "Sin sesión" });
      }),
    );
    renderAt("/nosotros");

    const footer = within(await screen.findByRole("contentinfo"));
    expect(await footer.findByRole("link", { name: "Aliado de Prueba" })).toHaveAttribute("href", "/aliados/7");
    expect(footer.getByRole("link", { name: "Aseo" })).toHaveAttribute("href", "/catalogo/aseo");
    // Solo las públicas, con su nombre corto (D3)
    expect(footer.getByRole("link", { name: "Datos personales" })).toHaveAttribute("href", "/politicas/datos-personales");
    expect(footer.queryByRole("link", { name: /protección personal/ })).not.toBeInTheDocument();
    expect(footer.getByRole("link", { name: "Ibagué, Tolima" })).toHaveAttribute("href", "/contacto");
  });

  it("Nosotros tiene su título y sus secciones", async () => {
    renderAt("/nosotros");

    expect(await screen.findByRole("heading", { level: 1 })).toBeInTheDocument();
    for (const name of ["Quiénes somos", "Nuestro modelo", "Cobertura regional", "Nuestra línea de tiempo", "Políticas y cultura"]) {
      expect(screen.getByRole("heading", { level: 2, name })).toBeInTheDocument();
    }
    // Las etiquetas de la franja y la cultura junto a las políticas públicas, cada una con su imagen (D2 y D3)
    for (const chip of ["Fundada en 1972", "Neiva, Huila", "4 departamentos", "4 sedes"]) expect(screen.getByText(chip)).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 3, name: "Lo que nos define" })).toBeInTheDocument();
    const policies = within(screen.getByRole("heading", { level: 3, name: "Políticas corporativas" }).parentElement!);
    const toPolicies = policies.getAllByRole("link").filter((link) => link.getAttribute("href")?.startsWith("/politicas/"));
    expect(toPolicies).toHaveLength(publicPolicies.length);
    expect(policies.getByRole("link", { name: /acoso laboral/i }).querySelector("img")).not.toBeNull();
  });

  it("las políticas se listan y cada una abre su texto completo", async () => {
    const router = renderAt("/politicas");

    expect(await screen.findByRole("heading", { level: 1, name: "Políticas y normativas" })).toBeInTheDocument();
    const main = within(screen.getByRole("main"));
    expect(within(screen.getByRole("region", { name: "Políticas corporativas" })).getAllByRole("link")).toHaveLength(publicPolicies.length);
    expect(screen.queryByRole("region", { name: "Políticas internas" })).not.toBeInTheDocument();

    await userEvent.click(main.getByRole("link", { name: /Tratamiento de datos personales/ }));
    expect(router.state.location.pathname).toBe("/politicas/datos-personales");
    expect(await screen.findByRole("heading", { level: 2, name: "III. Derechos de los titulares" })).toBeInTheDocument();
    expect(screen.getByText("Ley 1581 de 2012")).toBeInTheDocument();
  });

  it("una política que no existe muestra la página de no encontrada", async () => {
    renderAt("/politicas/no-existe");

    expect(await screen.findByRole("heading", { level: 1, name: "No encontramos esta página" })).toBeInTheDocument();
  });

  it("Contacto muestra los municipios que atiende cada agencia, sin sesión", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = input instanceof Request ? input.url : String(input);
        if (url.includes("/locations/coverage")) {
          return json(200, {
            items: [
              { agencyId: 1, name: "Sede", municipalityName: "Palermo", departmentName: "Huila", isHeadquarters: true, municipalities: [{ municipalityId: 10, name: "Aipe", departmentName: "Huila" }, { municipalityId: 11, name: "Neiva", departmentName: "Huila" }] },
              { agencyId: 2, name: "Sur", municipalityName: "Puerto Asis", departmentName: "Putumayo", isHeadquarters: false, municipalities: [{ municipalityId: 20, name: "Orito", departmentName: "Putumayo" }] },
            ],
          });
        }
        return json(401, { code: "invalid_refresh_token", status: 401, title: "Sin sesión" });
      }),
    );
    renderAt("/contacto");

    const panel = await screen.findByRole("tabpanel");
    await userEvent.click(await within(panel).findByText("Municipios de cobertura (2)"));
    expect(within(panel).getByText("Aipe")).toBeVisible();

    // "Puerto Asis" sin tilde en la API es la pestaña "Puerto Asís"
    await userEvent.click(screen.getByRole("tab", { name: /Puerto Asís/ }));
    expect(await within(screen.getByRole("tabpanel")).findByText("Municipios de cobertura (1)")).toBeInTheDocument();
  });

  it("Contacto muestra una agencia y cambia con las pestañas, también con las flechas", async () => {
    renderAt("/contacto");

    const tabs = await screen.findAllByRole("tab");
    expect(tabs).toHaveLength(agencies.length);
    expect(tabs[0]).toHaveAttribute("aria-selected", "true");
    expect(screen.getByRole("tabpanel")).toHaveTextContent(agencies[0].address);

    await userEvent.click(tabs[1]);
    expect(tabs[1]).toHaveAttribute("aria-selected", "true");
    expect(screen.getByRole("tabpanel")).toHaveTextContent(agencies[1].address);
    // El mapa espera a que lo pidan (TD-027)
    await userEvent.click(screen.getByRole("button", { name: "Ver mapa" }));
    expect(screen.getByTitle(`Mapa de la sede de ${agencies[1].name}`)).toHaveAttribute("src", agencies[1].mapUrl);
    tabs[1].focus();

    await userEvent.keyboard("{ArrowRight}");
    expect(tabs[2]).toHaveFocus();
    expect(screen.getByRole("tabpanel")).toHaveTextContent(agencies[2].address);
  });

  it("en el celular, el menú abre los enlaces y se cierra al navegar o con Escape", async () => {
    const router = renderAt("/");

    const toggle = await screen.findByRole("button", { name: "Abrir menú" });
    expect(toggle).toHaveAttribute("aria-expanded", "false");
    expect(screen.queryByRole("navigation", { name: "Menú" })).not.toBeInTheDocument();

    await userEvent.click(toggle);
    expect(toggle).toHaveAttribute("aria-expanded", "true");
    expect(toggle).toHaveAccessibleName("Cerrar menú");
    const menu = screen.getByRole("navigation", { name: "Menú" });
    // Sin sesión, Ingresar pasa al menú para que el logo tenga espacio
    for (const name of ["Nosotros", "Contacto", "Ingresar"]) {
      expect(within(menu).getByRole("link", { name })).toBeInTheDocument();
    }

    await userEvent.click(within(menu).getByRole("link", { name: "Contacto" }));
    expect(router.state.location.pathname).toBe("/contacto");
    expect(toggle).toHaveAttribute("aria-expanded", "false");

    await userEvent.click(toggle);
    await userEvent.keyboard("{Escape}");
    expect(toggle).toHaveAttribute("aria-expanded", "false");
    expect(toggle).toHaveFocus();
  });

  it("el encabezado y el pie llevan a Nosotros y Contacto", async () => {
    renderAt("/");

    const header = await screen.findByRole("banner");
    expect(within(header).getByRole("link", { name: "Nosotros" })).toHaveAttribute("href", "/nosotros");
    expect(within(header).getByRole("link", { name: "Contacto" })).toHaveAttribute("href", "/contacto");

    const footer = screen.getByRole("contentinfo");
    expect(within(footer).getByRole("link", { name: "Nosotros" })).toHaveAttribute("href", "/nosotros");
    expect(within(footer).getByRole("link", { name: "Contacto" })).toHaveAttribute("href", "/contacto");
  });
});
