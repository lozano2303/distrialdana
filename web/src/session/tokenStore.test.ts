import { describe, expect, it, vi } from "vitest";

import { authenticatedFetch, TokenStore } from "./tokenStore";

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

describe("TokenStore", () => {
  it("varias peticiones comparten una sola renovación", async () => {
    const doFetch = vi.fn(async () => json(200, { accessToken: "nuevo", expiresIn: 900 }));
    const store = new TokenStore(doFetch);

    const results = await Promise.all([store.refresh(), store.refresh(), store.refresh()]);

    expect(results).toEqual([true, true, true]);
    expect(doFetch).toHaveBeenCalledTimes(1);
    expect(store.current).toBe("nuevo");
    store.clear();
  });

  it("si la cookie ya no sirve, queda sin sesión y avisa", async () => {
    const store = new TokenStore(async () => json(401, { code: "invalid_refresh_token", status: 401, title: "x" }));
    const seen: (string | null)[] = [];
    store.subscribe((token) => seen.push(token));
    store.set("viejo", 900);

    expect(await store.refresh()).toBe(false);
    expect(store.current).toBeNull();
    expect(seen.at(-1)).toBeNull();
  });

  it("recuerda que la sesión se cerró en otro lado para avisar, y lo olvida al volver a ingresar", async () => {
    const store = new TokenStore(async () => json(401, { code: "invalid_refresh_token", status: 401, title: "x" }));
    store.set("viejo", 900);

    await store.refresh();
    expect(store.sessionEnded).toBe(true);

    store.set("nuevo", 900);
    expect(store.sessionEnded).toBe(false);
    store.clear();
  });

  it("al abrir la página sin sesión no hay nada que avisar", async () => {
    const store = new TokenStore(async () => json(401, { code: "invalid_refresh_token", status: 401, title: "x" }));

    await store.refresh();

    expect(store.sessionEnded).toBe(false);
  });

  it("endSession la cierra y la marca, como cuando el tiempo real dice que se cerró", () => {
    const store = new TokenStore();
    store.set("actual", 900);

    store.endSession();

    expect(store.current).toBeNull();
    expect(store.sessionEnded).toBe(true);
  });

  it("fresh renueva cuando falta menos de un minuto", async () => {
    let now = 0;
    const doFetch = vi.fn(async () => json(200, { accessToken: "renovado", expiresIn: 900 }));
    const store = new TokenStore(doFetch, () => now);
    store.set("actual", 900);

    expect(await store.fresh()).toBe("actual");
    now = 850_000;
    expect(await store.fresh()).toBe("renovado");
    expect(doFetch).toHaveBeenCalledTimes(1);
    store.clear();
  });

  it("dos pestañas no renuevan a la vez: comparten un candado y la segunda usa la cookie ya cambiada", async () => {
    // El candado de las pestañas (Web Locks en el navegador), simulado: una tarea a la vez
    let queue: Promise<unknown> = Promise.resolve();
    const lock = <T>(task: () => Promise<T>): Promise<T> => {
      const run = queue.then(task, task);
      queue = run.catch(() => undefined);
      return run;
    };
    let inFlight = 0;
    let maxInFlight = 0;
    const doFetch = vi.fn(async () => {
      inFlight++;
      maxInFlight = Math.max(maxInFlight, inFlight);
      await new Promise((resolve) => setTimeout(resolve, 5));
      inFlight--;
      return json(200, { accessToken: "nuevo", expiresIn: 900 });
    });
    const firstTab = new TokenStore(doFetch, Date.now, lock);
    const secondTab = new TokenStore(doFetch, Date.now, lock);

    expect(await Promise.all([firstTab.refresh(), secondTab.refresh()])).toEqual([true, true]);
    expect(doFetch).toHaveBeenCalledTimes(2);
    expect(maxInFlight).toBe(1);
    firstTab.clear();
    secondTab.clear();
  });
});

describe("authenticatedFetch", () => {
  it("pone el token y X-Requested-With, y ante un 401 renueva una vez y repite", async () => {
    const seen: (string | null)[] = [];
    const api = vi.fn(async (request: Request) => {
      seen.push(request.headers.get("Authorization"));
      expect(request.headers.get("X-Requested-With")).toBe("XMLHttpRequest");
      return request.headers.get("Authorization") === "Bearer nuevo" ? json(200, { ok: true }) : json(401, {});
    });
    const store = new TokenStore(async () => json(200, { accessToken: "nuevo", expiresIn: 900 }));
    store.set("vencido", 900);

    const response = await authenticatedFetch(store, api as unknown as typeof fetch)("http://localhost/api/v1/security/me");

    expect(response.status).toBe(200);
    expect(seen).toEqual(["Bearer vencido", "Bearer nuevo"]);
    store.clear();
  });

  it("no renueva por un 401 de las rutas de /auth (contraseña incorrecta)", async () => {
    const refresh = vi.fn(async () => json(200, { accessToken: "nuevo", expiresIn: 900 }));
    const store = new TokenStore(refresh);
    store.set("actual", 900);
    const api = vi.fn(async () => json(401, { code: "invalid_credentials" }));

    const response = await authenticatedFetch(store, api as unknown as typeof fetch)("http://localhost/api/v1/security/auth/login", {
      method: "POST",
      body: "{}",
    });

    expect(response.status).toBe(401);
    expect(refresh).not.toHaveBeenCalled();
    expect(api).toHaveBeenCalledTimes(1);
    store.clear();
  });
});
