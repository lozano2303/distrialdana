// La sesión de la app de campo (07-api/authentication.md): el token de acceso vive solo en memoria y el de renovación
// en el almacenamiento seguro del dispositivo (Keychain en iOS, Keystore en Android). La app se identifica con
// X-Client-Type: field-app, así que el token de renovación va y viene en el cuerpo y no en una cookie.
import * as SecureStore from "expo-secure-store";

const REFRESH_PATH = "/api/v1/security/auth/refresh";
const REFRESH_KEY = "refreshToken";
/** Se renueva un minuto antes de vencer. */
const MARGIN_MS = 60_000;

/** Los encabezados que la app manda siempre. */
export const CLIENT_HEADERS = { "X-Requested-With": "XMLHttpRequest", "X-Client-Type": "field-app" } as const;

/** Lo que responde la API al ingresar o renovar, cuando el cliente es la app. */
export interface StartedSession {
  accessToken: string;
  expiresIn: number;
  refreshToken?: string | null;
}

type Listener = (token: string | null) => void;

export class TokenStore {
  private token: string | null = null;
  private expiresAt = 0;
  private refreshing: Promise<boolean> | null = null;
  private timer: ReturnType<typeof setTimeout> | undefined;
  private readonly listeners = new Set<Listener>();

  constructor(
    private readonly origin: string,
    private readonly doFetch: typeof fetch = (input, init) => fetch(input, init),
    private readonly now: () => number = () => Date.now(),
  ) {}

  get current(): string | null {
    return this.token;
  }

  /** Empieza o sigue una sesión con lo que respondió la API. */
  async start(session: StartedSession): Promise<void> {
    if (session.refreshToken) {
      await SecureStore.setItemAsync(REFRESH_KEY, session.refreshToken);
    }
    this.token = session.accessToken;
    this.expiresAt = this.now() + session.expiresIn * 1000;
    clearTimeout(this.timer);
    const wait = Math.max(this.expiresAt - this.now() - MARGIN_MS, 0);
    this.timer = setTimeout(() => void this.refresh(), wait);
    this.emit();
  }

  /** Cierra la sesión en el dispositivo: olvida los dos tokens. */
  async clear(): Promise<void> {
    this.stop();
    this.token = null;
    this.expiresAt = 0;
    await SecureStore.deleteItemAsync(REFRESH_KEY);
    this.emit();
  }

  /** Olvida la sesión en memoria sin avisar a nadie. Solo para las pruebas, entre una y otra. */
  reset(): void {
    this.stop();
    this.token = null;
    this.expiresAt = 0;
    this.refreshing = null;
    this.listeners.clear();
  }

  /** Deja de renovar sola (al desmontar o en las pruebas). */
  stop(): void {
    clearTimeout(this.timer);
  }

  /**
   * Pide un token nuevo con el guardado. Si varias peticiones lo piden a la vez, comparten la misma renovación: el
   * servidor rota el token de renovación y usar uno ya cambiado revocaría la sesión entera.
   */
  refresh(): Promise<boolean> {
    this.refreshing ??= this.doRefresh().finally(() => {
      this.refreshing = null;
    });
    return this.refreshing;
  }

  subscribe(listener: Listener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private async doRefresh(): Promise<boolean> {
    const saved = await SecureStore.getItemAsync(REFRESH_KEY);
    if (!saved) {
      return false;
    }
    let response: Response;
    try {
      response = await this.doFetch(`${this.origin}${REFRESH_PATH}`, {
        method: "POST",
        headers: { ...CLIENT_HEADERS, "Content-Type": "application/json" },
        body: JSON.stringify({ refreshToken: saved }),
      });
    } catch {
      // Sin red: el token guardado sigue sirviendo para intentar después
      return false;
    }
    if (!response.ok) {
      await this.clear();
      return false;
    }
    await this.start((await response.json()) as StartedSession);
    return true;
  }

  private emit(): void {
    this.listeners.forEach((listener) => listener(this.token));
  }
}

/**
 * Un fetch que pone el token y los encabezados de la app. Si la API responde 401, renueva una sola vez y repite la
 * petición; si no se puede renovar, devuelve el 401 para que la app lleve a ingresar.
 */
export function authenticatedFetch(store: TokenStore, doFetch: typeof fetch = (i, n) => fetch(i, n)): typeof fetch {
  return async (input, init) => {
    const original = new Request(input, init);
    const send = (token: string | null) => {
      const request = original.clone();
      Object.entries(CLIENT_HEADERS).forEach(([name, value]) => request.headers.set(name, value));
      if (token) {
        request.headers.set("Authorization", `Bearer ${token}`);
      }
      return doFetch(request);
    };
    const response = await send(store.current);
    if (response.status !== 401 || !store.current || original.url.includes("/security/auth/")) {
      return response;
    }
    return (await store.refresh()) ? send(store.current) : response;
  };
}
