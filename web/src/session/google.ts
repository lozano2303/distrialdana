// Google Identity Services: el script oficial que pinta el botón "Continuar con Google" y le entrega a la web el
// token de identidad. La API lo valida (07-api/authentication.md); la web nunca ve la contraseña de Google.

export interface GoogleCredential {
  credential: string;
}

interface GoogleButtonOptions {
  type?: "standard" | "icon";
  theme?: "outline" | "filled_blue" | "filled_black";
  size?: "large" | "medium" | "small";
  text?: "signin_with" | "signup_with" | "continue_with" | "signin";
  shape?: "rectangular" | "pill" | "circle" | "square";
  logo_alignment?: "left" | "center";
  width?: number;
  locale?: string;
}

export interface GoogleAccountsId {
  initialize(options: {
    client_id: string;
    callback: (response: GoogleCredential) => void;
    context?: "signin" | "signup" | "use";
    ux_mode?: "popup" | "redirect";
    cancel_on_tap_outside?: boolean;
  }): void;
  renderButton(parent: HTMLElement, options: GoogleButtonOptions): void;
}

declare global {
  interface Window {
    google?: { accounts: { id: GoogleAccountsId } };
  }
}

const SCRIPT_URL = "https://accounts.google.com/gsi/client";

let loading: Promise<GoogleAccountsId> | null = null;

/** Carga el script de Google una sola vez y solo en las pantallas que lo usan (ingresar y crear cuenta). */
export function loadGoogle(): Promise<GoogleAccountsId> {
  if (window.google?.accounts?.id) return Promise.resolve(window.google.accounts.id);
  loading ??= new Promise<GoogleAccountsId>((resolve, reject) => {
    const script = document.createElement("script");
    script.src = SCRIPT_URL;
    script.async = true;
    script.defer = true;
    script.onload = () => (window.google?.accounts?.id ? resolve(window.google.accounts.id) : reject(new Error("Google no cargó")));
    script.onerror = () => {
      loading = null;
      reject(new Error("Google no cargó"));
    };
    document.head.appendChild(script);
  });
  return loading;
}

export const googleClientId = (): string => import.meta.env.VITE_GOOGLE_CLIENT_ID?.trim() ?? "";
