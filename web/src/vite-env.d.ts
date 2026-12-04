/// <reference types="vite/client" />

declare module "*.module.css" {
  const classes: Record<string, string>;
  export default classes;
}

interface ImportMetaEnv {
  /** El client ID web de Google (el mismo del backend). Vacío: no aparece el botón de Google. */
  readonly VITE_GOOGLE_CLIENT_ID?: string;
  /** El número de WhatsApp de atención, con indicativo. Vacío: no aparece el botón (Q-066). */
  readonly VITE_WHATSAPP_NUMBER?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
