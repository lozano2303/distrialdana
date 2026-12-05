import { fireEvent, screen } from "@testing-library/react-native";
import * as SecureStore from "expo-secure-store";

import { advisor, customer, json, merchandiser, pathOf, renderApp, serve } from "../fakeServer";

// Ingresar (HU-SEC-002), la restricción por rol (HU-CAT-004 CA3) y Cuenta, con las rutas reales de src/app.

describe("ingresar", () => {
  it("sin sesión guardada lleva a ingresar", async () => {
    await serve(undefined, { signedIn: false });

    const app = await renderApp("/");

    expect(await screen.findByRole("button", { name: "Ingresar" })).toBeTruthy();
    expect(app.getPathname()).toBe("/sign-in");
  });

  it("ingresa con correo y contraseña como la app de campo y abre el catálogo", async () => {
    const calls = await serve(
      (request) =>
        pathOf(request).endsWith("/auth/login")
          ? json(200, { accessToken: "token", expiresIn: 900, refreshToken: "nuevo" })
          : pathOf(request).endsWith("/partners")
            ? json(200, { items: [] })
            : undefined,
      { signedIn: false },
    );
    await renderApp("/sign-in");

    await fireEvent.changeText(await screen.findByLabelText("Correo"), "asesor@example.com");
    await fireEvent.changeText(screen.getByLabelText("Contraseña"), "clave-de-prueba");
    await fireEvent.press(screen.getByRole("button", { name: "Ingresar" }));

    expect(await screen.findByText("Aliados")).toBeTruthy();
    const login = calls.find((request) => pathOf(request).endsWith("/auth/login"))!;
    expect(login.headers.get("X-Client-Type")).toBe("field-app");
    expect(await login.json()).toEqual({ email: "asesor@example.com", password: "clave-de-prueba" });
    expect(await SecureStore.getItemAsync("refreshToken")).toBe("nuevo");
  });

  it("muestra el mensaje de la API cuando la cuenta está bloqueada", async () => {
    await serve(
      (request) =>
        pathOf(request).endsWith("/auth/login")
          ? json(423, {
              code: "account_locked",
              status: 423,
              title: "Cuenta bloqueada",
              detail: "Tu cuenta está bloqueada por intentos fallidos. Intenta de nuevo en 12 minutos.",
            })
          : undefined,
      { signedIn: false },
    );
    await renderApp("/sign-in");

    await fireEvent.changeText(await screen.findByLabelText("Correo"), "asesor@example.com");
    await fireEvent.changeText(screen.getByLabelText("Contraseña"), "otra");
    await fireEvent.press(screen.getByRole("button", { name: "Ingresar" }));

    expect(await screen.findByText(/bloqueada por intentos fallidos/)).toBeTruthy();
  });

  it("pide correo y contraseña antes de llamar a la API", async () => {
    const calls = await serve(undefined, { signedIn: false });
    await renderApp("/sign-in");

    await fireEvent.press(await screen.findByRole("button", { name: "Ingresar" }));

    expect(await screen.findByText("Escribe tu correo")).toBeTruthy();
    expect(screen.getByText("Escribe tu contraseña")).toBeTruthy();
    expect(calls.some((request) => pathOf(request).endsWith("/auth/login"))).toBe(false);
  });
});

describe("quién usa la app", () => {
  it("una cuenta que no es de asesor ni de mercaderista no ve el catálogo", async () => {
    await serve(undefined, { me: customer });

    await renderApp("/");

    expect(await screen.findByText("Esta app es para asesores y mercaderistas")).toBeTruthy();
    expect(screen.queryByText("Aliados")).toBeNull();
    expect(screen.getByRole("button", { name: "Cerrar sesión" })).toBeTruthy();
  });

  it("con la sesión guardada y sin red, ofrece reintentar en vez de pedir ingresar", async () => {
    await SecureStore.setItemAsync("refreshToken", "guardado");
    globalThis.fetch = jest.fn(async () => {
      throw new TypeError("Network request failed");
    }) as typeof fetch;

    await renderApp("/");

    expect(await screen.findByRole("button", { name: "Reintentar" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Ingresar" })).toBeNull();
  });
});

describe("sin internet", () => {
  /** Entra una vez con red (así queda guardado el perfil) y luego se queda sin red. */
  async function signedInBeforeThenOffline() {
    await serve((request) => (pathOf(request).endsWith("/partners") ? json(200, { items: [] }) : undefined), { me: merchandiser });
    await renderApp("/account");
    await screen.findByText("Marta Ruiz");
    globalThis.fetch = jest.fn(async () => {
      throw new TypeError("Network request failed");
    }) as typeof fetch;
  }

  it("con el perfil guardado entra sin pedir ingresar ni reintentar", async () => {
    await signedInBeforeThenOffline();

    await renderApp("/account");

    expect(await screen.findByText("Marta Ruiz")).toBeTruthy();
    expect(screen.getByText("Mercaderista")).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Reintentar" })).toBeNull();
  });

  it("si nunca descargó el catálogo, lo dice y lleva a Descargas", async () => {
    await signedInBeforeThenOffline();

    await renderApp("/catalog");

    expect(await screen.findByText(/Todavía no has descargado el catálogo/)).toBeTruthy();
    expect(screen.getByRole("link", { name: "Ir a Descargas" })).toBeTruthy();
  });

  it("cerrar sesión borra también el perfil guardado", async () => {
    await signedInBeforeThenOffline();
    await renderApp("/account");

    await fireEvent.press(await screen.findByRole("button", { name: "Cerrar sesión" }));

    expect(await screen.findByRole("button", { name: "Ingresar" })).toBeTruthy();
    expect(await SecureStore.getItemAsync("profile")).toBeNull();
  });
});

describe("cuenta", () => {
  it("muestra el nombre y el rol, y cerrar sesión borra el token del dispositivo", async () => {
    const calls = await serve(undefined, { me: merchandiser });
    await renderApp("/account");

    expect(await screen.findByText("Marta Ruiz")).toBeTruthy();
    expect(screen.getByText("Mercaderista")).toBeTruthy();

    await fireEvent.press(screen.getByRole("button", { name: "Cerrar sesión" }));

    expect(await screen.findByRole("button", { name: "Ingresar" })).toBeTruthy();
    expect(await SecureStore.getItemAsync("refreshToken")).toBeNull();
    expect(calls.some((request) => pathOf(request).endsWith("/auth/logout"))).toBe(true);
  });

  it("al asesor le muestra su rol con el nombre que usa la empresa", async () => {
    await serve(undefined, { me: advisor });
    await renderApp("/account");

    expect(await screen.findByText("Asesor comercial")).toBeTruthy();
  });
});
