// Lo que ven los buscadores: títulos, descripción, qué páginas se indexan, robots.txt y sitemap.xml.
//
// Sin React ni DOM: vite.config.ts también lo usa al construir para escribir robots.txt y sitemap.xml.

import { company } from "./content";
import { publicPolicies } from "./policies";

export const siteName = company.tradeName;

/** El título del inicio, el de la propuesta aprobada. Las demás páginas llevan "Página | Distrialdana". */
export const homeTitle = `${siteName} — Distribuidora mayorista desde 1972`;

/** La descripción del inicio, la de la propuesta aprobada. También va fija en index.html. */
export const defaultDescription =
  `${company.legalName}: distribuidora mayorista de consumo masivo desde ${company.founded}. Confitería, alimentos y ` +
  "aseo para tiendas y supermercados en Huila, Caquetá, Tolima y Putumayo.";

export const pageTitle = (title?: string) => (title ? `${title} | ${siteName}` : homeTitle);

/** Las páginas públicas que van en el sitemap. Las del catálogo con datos (líneas, aliados, productos) salen de la API. */
export const publicRoutes: string[] = [
  "/",
  "/nosotros",
  "/contacto",
  "/catalogo",
  "/politicas",
  "/aviso-legal",
  // Las del personal no se rastrean (D3)
  ...publicPolicies.map((p) => `/politicas/${p.slug}`),
];

/** Lo que no se rastrea: la sesión, la cuenta, el panel, la búsqueda y la API. */
const privatePaths = ["/panel", "/cuenta", "/ingresar", "/registro", "/activar", "/recuperar", "/buscar", "/api/", "/ws"];

const withoutSlash = (siteUrl: string) => siteUrl.replace(/\/+$/, "");

/** robots.txt. El sitemap necesita la dirección completa: sin dominio todavía (Q-004), no se anuncia. */
export function robotsTxt(siteUrl: string | undefined): string {
  const lines = ["User-agent: *", ...privatePaths.map((p) => `Disallow: ${p}`)];
  if (siteUrl) lines.push("", `Sitemap: ${withoutSlash(siteUrl)}/sitemap.xml`);
  return lines.join("\n") + "\n";
}

export function sitemapXml(siteUrl: string, routes: string[] = publicRoutes): string {
  const base = withoutSlash(siteUrl);
  const urls = routes.map((r) => `  <url><loc>${base}${r}</loc></url>`).join("\n");
  return (
    '<?xml version="1.0" encoding="UTF-8"?>\n' +
    '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n' +
    `${urls}\n` +
    "</urlset>\n"
  );
}
