// El token de acceso vive solo en memoria (07-api/authentication.md). Al cargar la página o antes de que venza,
// se pide uno nuevo con la cookie de renovación, que es HttpOnly y solo viaja a /api/v1/security/auth.

const REFRESH_URL = "/api/v1/security/auth/refresh";
/** Se renueva un minuto antes de vencer. */
const MARGIN_MS = 60_000;

type Listener = (token: string | null) => void;

/** Corre una tarea con un candado compartido entre las pestañas del mismo sitio. */
export type TabLock = <T>(task: () => Promise<T>) => Promise<T>;

/**
 * Web Locks: una sola pestaña renueva a la vez. La cookie de renovación es la misma para todas y el servidor la cambia
 * en cada uso; si dos pestañas la mandaran a la vez, la segunda contaría como reúso y cerraría la sesión (hallazgo
 * S-03). Con el candado, la segunda espera y sale con la cookie nueva. Sin Web Locks, se renueva sin candado.
 */
const browserTabLock: TabLock = <T>(task: () => Promise<T>) =>
  typeof navigator !== "undefined" && navigator.locks
    ? // request devuelve lo mismo que la tarea; sus tipos lo envuelven en una promesa de más
      (navigator.locks.request("distrialdana-refresh", task) as Promise<T>)
    : task();

/**
 * Por qué terminó la sesión: se cerró, la cuenta se suspendió o se desactivó, o falló la contraseña al confirmarla
 * hasta bloquear la cuenta (HU-SEC-004 CA6).
 */
export type EndReason = "closed" | "account_disabled" | "reauth_failed";

export class TokenStore {
  private token: string | null = null;
  private expiresAt = 0;
  private ended: EndReason | null = null;
  private refreshing: Promise<boolean> | null = null;
  private timer: ReturnType<typeof setTimeout> | undefined;
  private readonly listeners = new Set<Listener>();

  constructor(
    private readonly doFetch: typeof fetch = (input, init) => fetch(input, init),
    private readonly now: () => number = () => Date.now(),
    private readonly tabLock: TabLock = browserTabLock,
  ) {}

  get current(): string | null {
    return this.token;
  }

  /** La sesión se cerró en el servidor (otro dispositivo, cambio de contraseña, administrador): hay que avisar. */
  get sessionEnded(): boolean {
    return this.ended !== null;
  }

  /** Por qué se cerró: "account_disabled" si suspendieron o desactivaron la cuenta (código 4004). */
  get endReason(): EndReason | null {
    return this.ended;
  }

  set(token: string, expiresInSeconds: number): void {
    this.token = token;
    this.ended = null;
    this.expiresAt = this.now() + expiresInSeconds * 1000;
    clearTimeout(this.timer);
    const wait = Math.max(this.expiresAt - this.now() - MARGIN_MS, 0);
    this.timer = setTimeout(() => void this.refresh(), wait);
    this.emit();
  }

  /** El servidor dijo que la sesión se cerró (el tiempo real con el código 4003, o 4004 si fue la cuenta). */
  endSession(reason: EndReason = "closed"): void {
    // Vale la primera razón: el tiempo real avisa 4003 justo después del 401 con session_closed
    this.ended ??= reason;
    this.clear();
  }

  clear(): void {
    this.token = null;
    this.expiresAt = 0;
    clearTimeout(this.timer);
    this.emit();
  }

  /**
   * Pide un token nuevo con la cookie. Si varias peticiones lo piden a la vez, comparten la misma renovación: el
   * servidor rota el token de renovación y usar uno ya cambiado revocaría la sesión entera. Entre pestañas, lo
   * mismo lo cuida el candado.
   */
  refresh(): Promise<boolean> {
    this.refreshing ??= this.tabLock(() => this.doRefresh()).finally(() => {
      this.refreshing = null;
    });
    return this.refreshing;
  }

  /** Un token que sirva al menos un minuto más, renovándolo si hace falta. */
  async fresh(): Promise<string | null> {
    if (this.token && this.expiresAt - this.now() > MARGIN_MS) {
      return this.token;
    }
    return (await this.refresh()) ? this.token : null;
  }

  subscribe(listener: Listener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private async doRefresh(): Promise<boolean> {
    try {
      const response = await this.doFetch(REFRESH_URL, {
        method: "POST",
        credentials: "same-origin",
        headers: { "X-Requested-With": "XMLHttpRequest" },
      });
      if (!response.ok) {
        // Si había sesión y ya no se puede renovar, se cerró en el servidor (ADR-006)
        if (this.token) this.ended = "closed";
        this.clear();
        return false;
      }
      const body = (await response.json()) as { accessToken: string; expiresIn: number };
      this.set(body.accessToken, body.expiresIn);
      return true;
    } catch {
      // Sin red: se deja como está y se vuelve a intentar con la siguiente petición
      return false;
    }
  }

  private emit(): void {
    this.listeners.forEach((listener) => listener(this.token));
  }
}

/**
 * Un fetch que pone el token y el encabezado X-Requested-With. Si la API responde 401, renueva una sola vez y repite
 * la petición; si no se puede renovar, devuelve el 401 para que la pantalla lleve a ingresar.
 */
export function authenticatedFetch(store: TokenStore, doFetch: typeof fetch = (i, n) => fetch(i, n)): typeof fetch {
  return async (input, init) => {
    const original = new Request(input, init);
    const send = (token: string | null) => {
      const request = original.clone();
      request.headers.set("X-Requested-With", "XMLHttpRequest");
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
