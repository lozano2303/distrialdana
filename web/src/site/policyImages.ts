// Las imágenes de las políticas, de la propuesta. Van aparte de policies.ts porque vite.config.ts importa el sitemap
// (seo.ts → policies.ts) y no puede cargar imágenes. Las del personal no tienen: llevan un ícono.
import acosoLaboral from "../assets/policies/acoso-laboral.webp";
import datosPersonales from "../assets/policies/datos-personales.webp";
import seguridadSalud from "../assets/policies/seguridad-salud-trabajo.webp";

export const policyImages: Record<string, string> = {
  "datos-personales": datosPersonales,
  "acoso-laboral": acosoLaboral,
  "seguridad-salud-trabajo": seguridadSalud,
};
