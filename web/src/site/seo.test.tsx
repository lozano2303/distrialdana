import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { routes } from "../router";
import { SessionProvider } from "../session/SessionProvider";
import { agencies, company, companyNit, serviceChannels } from "./content";
import { policies, publicPolicies, staffPolicies } from "./policies";
import { homeTitle, publicRoutes, robotsTxt, sitemapXml } from "./seo";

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

const description = () => document.head.querySelector<HTMLMetaElement>('meta[name="description"]')?.content;
const robots = () => document.head.querySelector<HTMLMetaElement>('meta[name="robots"]')?.content;

/** Los datos estructurados de la página, ya leídos como JSON. */
function structuredData() {
  return [...document.querySelectorAll('script[type="application/ld+json"]')].map((s) => JSON.parse(s.textContent ?? ""));
}

describe("Títulos, descripciones e indexación", () => {
  beforeEach(() => {
    // Sin sesión. El catálogo y la cobertura responden vacío: aquí solo importa la cabecera de la página
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = input instanceof Request ? input.url : String(input);
        if (url.includes("/catalog/") || url.includes("/locations/")) return json(200, { items: [] });
        return json(401, { code: "invalid_refresh_token", status: 401, title: "Sin sesión" });
      }),
    );
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    document.title = "";
  });

  it("el inicio lleva el título y la descripción de la empresa, y se puede indexar", async () => {
    renderAt("/");

    await screen.findByRole("heading", { level: 1 });
    expect(document.title).toBe(homeTitle);
    expect(description()).toContain("distribuidora mayorista");
    expect(robots()).toBeUndefined();
  });

  it.each([
    ["/nosotros", "Nosotros | Distrialdana"],
    ["/contacto", "Contacto | Distrialdana"],
    ["/catalogo", "Catálogo | Distrialdana"],
    ["/politicas", "Políticas | Distrialdana"],
  ])("%s tiene su propio título", async (path, title) => {
    renderAt(path);

    await screen.findByRole("heading", { level: 1 });
    expect(document.title).toBe(title);
    expect(description()).toBeTruthy();
  });

  it("cada política usa su título y su resumen", async () => {
    const policy = policies[0]!;
    renderAt(`/politicas/${policy.slug}`);

    await screen.findByRole("heading", { level: 1, name: policy.title });
    expect(document.title).toBe(`${policy.title} | Distrialdana`);
    expect(description()).toBe(policy.summary);
  });

  it.each(["/ingresar", "/registro", "/recuperar", "/buscar?q=gomitas", "/una-pagina-que-no-existe"])(
    "%s no se indexa",
    async (path) => {
      renderAt(path);

      await screen.findByRole("heading", { level: 1 });
      expect(robots()).toBe("noindex");
    },
  );

  it("la página que no existe lo dice en el título", async () => {
    renderAt("/una-pagina-que-no-existe");

    await screen.findByRole("heading", { level: 1, name: "No encontramos esta página" });
    expect(document.title).toBe("Página no encontrada | Distrialdana");
  });

  it("al salir de una página sin indexar, la siguiente vuelve a ser indexable", async () => {
    const router = renderAt("/ingresar");
    await screen.findByRole("heading", { level: 1 });
    expect(robots()).toBe("noindex");

    await router.navigate("/nosotros");

    await waitFor(() => expect(document.title).toBe("Nosotros | Distrialdana"));
    expect(robots()).toBeUndefined();
  });
});

describe("Datos estructurados", () => {
  beforeEach(() => {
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

  it("el inicio describe a la empresa", async () => {
    renderAt("/");
    await screen.findByRole("heading", { level: 1 });

    const organization = structuredData().find((d) => d["@type"] === "Organization");
    expect(organization).toMatchObject({
      "@context": "https://schema.org",
      name: company.tradeName,
      legalName: company.legalName,
      foundingDate: company.founded,
      email: serviceChannels.email,
      taxID: companyNit,
    });
  });

  it("Contacto describe cada agencia con su dirección y teléfonos", async () => {
    renderAt("/contacto");
    await screen.findByRole("heading", { level: 1 });

    const stores = structuredData().filter((d) => d["@type"] === "WholesaleStore");
    expect(stores).toHaveLength(agencies.length);
    expect(stores[0]).toMatchObject({
      name: `${company.tradeName} ${agencies[0]!.name}`,
      address: { "@type": "PostalAddress", streetAddress: agencies[0]!.address, addressCountry: "CO" },
      telephone: agencies[0]!.phones[0],
    });
  });
});

describe("robots.txt y sitemap.xml", () => {
  it("robots.txt aparta lo privado y, con dominio, apunta al sitemap", () => {
    const withSite = robotsTxt("https://example.co");
    expect(withSite).toContain("Disallow: /panel");
    expect(withSite).toContain("Disallow: /cuenta");
    expect(withSite).toContain("Disallow: /api/");
    expect(withSite).toContain("Sitemap: https://example.co/sitemap.xml");

    expect(robotsTxt(undefined)).not.toContain("Sitemap:");
  });

  it("el sitemap trae cada página pública con la dirección completa", () => {
    const xml = sitemapXml("https://example.co/");

    expect(xml).toContain('<?xml version="1.0" encoding="UTF-8"?>');
    expect(xml).toContain("<loc>https://example.co/</loc>");
    expect(xml).toContain("<loc>https://example.co/nosotros</loc>");
    for (const policy of publicPolicies) expect(xml).toContain(`<loc>https://example.co/politicas/${policy.slug}</loc>`);
    // Las del personal no se rastrean
    for (const policy of staffPolicies) expect(xml).not.toContain(`/politicas/${policy.slug}<`);
    expect(xml).not.toContain("/panel");
  });

  it.each(publicRoutes)("%s, que va en el sitemap, existe", async (path) => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = input instanceof Request ? input.url : String(input);
        if (url.includes("/catalog/") || url.includes("/locations/")) return json(200, { items: [] });
        return json(401, { code: "invalid_refresh_token", status: 401, title: "Sin sesión" });
      }),
    );
    renderAt(path);

    await screen.findByRole("heading", { level: 1 });
    expect(screen.queryByRole("heading", { name: "No encontramos esta página" })).not.toBeInTheDocument();
    vi.unstubAllGlobals();
  });
});
