/// <reference types="vitest/config" />
import react from "@vitejs/plugin-react";
import { defineConfig, loadEnv, type Plugin } from "vite";

import { robotsTxt, sitemapXml } from "./src/site/seo";

// Dónde corren la API y el tiempo real. En Windows, localhost; desde WSL, el equipo anfitrión, que lo pone
// scripts/web-wsl.sh (10-devops/local-setup.md).
// (El tsconfig de la web no trae los tipos de Node: basta con declarar lo que se usa de process.)
declare const process: { env: Record<string, string | undefined> };
const backendHost = process.env.DISTRIALDANA_BACKEND_HOST ?? "localhost";

// En local, la web, la API y el tiempo real quedan en el mismo origen, como detrás de Caddy en producción
// (05-architecture/deployment.md): así la cookie de renovación (SameSite=Strict, ruta /api/v1/security/auth) funciona igual.
/**
 * Al construir, escribe robots.txt y, si hay dominio (SITE_URL), sitemap.xml y la imagen para redes. El dominio está por
 * confirmar (Q-004): sin él, robots.txt sale sin la línea del sitemap.
 */
function seoFiles(): Plugin {
  let siteUrl: string | undefined;
  return {
    name: "distrialdana-seo",
    apply: "build",
    configResolved(config) {
      siteUrl = loadEnv(config.mode, config.envDir || config.root, "SITE_URL").SITE_URL?.replace(/\/+$/, "") || undefined;
    },
    transformIndexHtml() {
      // Las redes piden la imagen con la dirección completa
      return siteUrl ? [{ tag: "meta", attrs: { property: "og:image", content: `${siteUrl}/icon-512.png` }, injectTo: "head" }] : [];
    },
    generateBundle() {
      this.emitFile({ type: "asset", fileName: "robots.txt", source: robotsTxt(siteUrl) });
      if (siteUrl) this.emitFile({ type: "asset", fileName: "sitemap.xml", source: sitemapXml(siteUrl) });
      else this.warn("Sin SITE_URL no se genera sitemap.xml (el dominio está por confirmar, Q-004)");
    },
  };
}

export default defineConfig({
  plugins: [react(), seoFiles()],
  // El .env es el de la raíz del monorepo, el mismo del backend. Vite solo le pasa a la web las variables VITE_*
  envDir: "..",
  server: {
    port: 5173,
    proxy: {
      "/api": { target: `http://${backendHost}:8080`, changeOrigin: false },
      "/ws": { target: `ws://${backendHost}:8090`, ws: true },
    },
  },
  test: {
    environment: "jsdom",
    setupFiles: ["./src/test/setup.ts"],
    css: { modules: { classNameStrategy: "non-scoped" } },
  },
});
