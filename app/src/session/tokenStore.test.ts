import * as SecureStore from "expo-secure-store";

import { authenticatedFetch, TokenStore } from "./tokenStore";

// La app guarda el token de renovación en el almacenamiento seguro y lo manda en el cuerpo, con
// X-Client-Type: field-app (07-api/authentication.md). El de acceso vive solo en memoria.

const ORIGIN = "http://api.test";
const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

function fakeFetch(...responses: Response[]) {
  const calls: Request[] = [];
  const doFetch = jest.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    calls.push(new Request(input, init));
    return responses.shift() ?? json(500, {});
  });
  return { doFetch: doFetch as unknown as typeof fetch, calls };
}

describe("TokenStore", () => {
  it("guarda el token de renovación en el almacenamiento seguro y el de acceso solo en memoria", async () => {
    const store = new TokenStore(ORIGIN, fakeFetch().doFetch);

    await store.start({ accessToken: "acceso", expiresIn: 900, refreshToken: "renovacion" });

    expect(store.current).toBe("acceso");
    expect(await SecureStore.getItemAsync("refreshToken")).toBe("renovacion");
    expect(await SecureStore.getItemAsync("accessToken")).toBeNull();
    store.stop();
  });

  it("sin token guardado no pide nada y queda sin sesión", async () => {
    const { doFetch } = fakeFetch();
    const store = new TokenStore(ORIGIN, doFetch);

    expect(await store.refresh()).toBe(false);
    expect(doFetch).not.toHaveBeenCalled();
  });

  it("renueva con el token guardado en el cuerpo y guarda el nuevo", async () => {
    await SecureStore.setItemAsync("refreshToken", "viejo");
    const { doFetch, calls } = fakeFetch(json(200, { accessToken: "nuevo-acceso", expiresIn: 900, refreshToken: "nuevo" }));
    const store = new TokenStore(ORIGIN, doFetch);

    expect(await store.refresh()).toBe(true);

    const request = calls[0];
    expect(request.url).toBe(`${ORIGIN}/api/v1/security/auth/refresh`);
    expect(request.headers.get("X-Client-Type")).toBe("field-app");
    expect(request.headers.get("X-Requested-With")).toBe("XMLHttpRequest");
    expect(await request.json()).toEqual({ refreshToken: "viejo" });
    expect(store.current).toBe("nuevo-acceso");
    expect(await SecureStore.getItemAsync("refreshToken")).toBe("nuevo");
    store.stop();
  });

  it("varias renovaciones a la vez comparten una sola petición: el servidor rota el token", async () => {
    await SecureStore.setItemAsync("refreshToken", "viejo");
    const { doFetch } = fakeFetch(json(200, { accessToken: "a", expiresIn: 900, refreshToken: "nuevo" }));
    const store = new TokenStore(ORIGIN, doFetch);

    const results = await Promise.all([store.refresh(), store.refresh(), store.refresh()]);

    expect(results).toEqual([true, true, true]);
    expect(doFetch).toHaveBeenCalledTimes(1);
    store.stop();
  });

  it("si el servidor rechaza la renovación, borra el token guardado", async () => {
    await SecureStore.setItemAsync("refreshToken", "vencido");
    const { doFetch } = fakeFetch(json(401, { code: "invalid_refresh_token", status: 401, title: "La sesión terminó" }));
    const store = new TokenStore(ORIGIN, doFetch);
    const listener = jest.fn();
    store.subscribe(listener);

    expect(await store.refresh()).toBe(false);

    expect(await SecureStore.getItemAsync("refreshToken")).toBeNull();
    expect(listener).toHaveBeenLastCalledWith(null);
  });

  it("sin red conserva el token guardado para intentar después", async () => {
    await SecureStore.setItemAsync("refreshToken", "guardado");
    const doFetch = jest.fn(async () => {
      throw new TypeError("Network request failed");
    }) as unknown as typeof fetch;
    const store = new TokenStore(ORIGIN, doFetch);

    expect(await store.refresh()).toBe(false);
    expect(await SecureStore.getItemAsync("refreshToken")).toBe("guardado");
  });
});

describe("authenticatedFetch", () => {
  it("pone el token, X-Client-Type y X-Requested-With en cada petición", async () => {
    const api = fakeFetch(json(200, {}));
    const store = new TokenStore(ORIGIN, fakeFetch().doFetch);
    await store.start({ accessToken: "acceso", expiresIn: 900, refreshToken: "r" });

    await authenticatedFetch(store, api.doFetch)(`${ORIGIN}/api/v1/security/me`);

    const request = api.calls[0];
    expect(request.headers.get("Authorization")).toBe("Bearer acceso");
    expect(request.headers.get("X-Client-Type")).toBe("field-app");
    expect(request.headers.get("X-Requested-With")).toBe("XMLHttpRequest");
    store.stop();
  });

  it("con un 401 renueva una vez y repite la petición", async () => {
    const auth = fakeFetch(json(200, { accessToken: "nuevo", expiresIn: 900, refreshToken: "r2" }));
    const store = new TokenStore(ORIGIN, auth.doFetch);
    await store.start({ accessToken: "vencido", expiresIn: 900, refreshToken: "r1" });
    const api = fakeFetch(json(401, { code: "unauthorized", status: 401, title: "Sin sesión" }), json(200, { ok: true }));

    const response = await authenticatedFetch(store, api.doFetch)(`${ORIGIN}/api/v1/security/me`);

    expect(response.status).toBe(200);
    expect(api.calls[1].headers.get("Authorization")).toBe("Bearer nuevo");
    store.stop();
  });
});
