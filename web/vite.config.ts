/// <reference types="vitest/config" />
import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

// En local, la web, la API y el tiempo real quedan en el mismo origen, como detrás de Caddy en producción
// (05-architecture/deployment.md): así la cookie de renovación (SameSite=Strict, ruta /api/v1/security/auth) funciona igual.
export default defineConfig({
  plugins: [react()],
  // El .env es el de la raíz del monorepo, el mismo del backend. Vite solo le pasa a la web las variables VITE_*
  envDir: "..",
  server: {
    port: 5173,
    proxy: {
      "/api": { target: "http://localhost:8080", changeOrigin: false },
      "/ws": { target: "ws://localhost:8090", ws: true },
    },
  },
  test: {
    environment: "jsdom",
    setupFiles: ["./src/test/setup.ts"],
    css: { modules: { classNameStrategy: "non-scoped" } },
  },
});
