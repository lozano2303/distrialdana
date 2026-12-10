import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { json, renderAt, serve } from "../test/fakeServer";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

const documents = {
  items: [
    { legalDocumentId: 1, documentType: "privacy_policy", version: "1.0", title: "la política de datos", contentUrl: "https://example.com/p", effectiveFrom: "2026-01-01T00:00:00Z" },
    { legalDocumentId: 2, documentType: "terms_of_service", version: "1.0", title: "los términos", contentUrl: "https://example.com/t", effectiveFrom: "2026-01-01T00:00:00Z" },
  ],
};

/** Un Google falso: el botón que "pinta" entrega un token de identidad al callback que registró la web. */
function fakeGoogle() {
  const initialize = vi.fn();
  window.google = {
    accounts: {
      id: {
        initialize,
        renderButton: (parent: HTMLElement) => {
          const button = document.createElement("button");
          button.type = "button";
          button.textContent = "Continuar con Google";
          button.onclick = () => initialize.mock.calls.at(-1)?.[0].callback({ credential: "token-de-google" });
          parent.replaceChildren(button);
        },
      },
    },
  };
  return initialize;
}

const googleCalls = (calls: Request[]) => calls.filter((request) => new URL(request.url).pathname.endsWith("/auth/google"));

describe("Entrar con Google", () => {
  beforeEach(() => vi.stubEnv("VITE_GOOGLE_CLIENT_ID", "client-de-prueba"));
  afterEach(() => {
    vi.unstubAllGlobals();
    delete window.google;
  });

  it("sin client ID no aparece el botón", async () => {
    vi.stubEnv("VITE_GOOGLE_CLIENT_ID", "");
    fakeGoogle();
    serve(undefined, { signedIn: false });
    renderAt("/ingresar");

    expect(await screen.findByRole("heading", { name: "Ingresar" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Continuar con Google" })).not.toBeInTheDocument();
  });

  it("viniendo de una página con sesión, también va al inicio", async () => {
    fakeGoogle();
    serve(
      (request) => {
        if (request.url.endsWith("/auth/google")) return json(200, { accessToken: "token", expiresIn: 900 });
      },
      { signedIn: false },
    );
    const router = renderAt("/cuenta/seguridad");

    await userEvent.click(await screen.findByRole("button", { name: "Continuar con Google" }));

    expect(await screen.findByRole("heading", { name: "Hola, Laura" })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe("/");
  });

  it("con una cuenta que ya existe, entra directo", async () => {
    const initialize = fakeGoogle();
    const calls = serve(
      (request) => {
        if (request.url.endsWith("/auth/google")) return json(200, { accessToken: "token", expiresIn: 900 });
      },
      { signedIn: false },
    );
    renderAt("/ingresar");

    await userEvent.click(await screen.findByRole("button", { name: "Continuar con Google" }));

    expect(await screen.findByRole("heading", { name: "Hola, Laura" })).toBeInTheDocument();
    expect(initialize.mock.calls[0][0]).toMatchObject({ client_id: "client-de-prueba", context: "signin" });
    const [google] = googleCalls(calls);
    expect(google.headers.get("X-Requested-With")).toBe("XMLHttpRequest");
    expect(await google.json()).toEqual({ idToken: "token-de-google" });
  });

  it("con un correo nuevo, pide aceptar los documentos y reenvía el mismo token", async () => {
    fakeGoogle();
    let attempts = 0;
    const calls = serve(
      (request) => {
        if (request.url.endsWith("/legal-documents/current")) return json(200, documents);
        if (request.url.endsWith("/auth/google")) {
          attempts += 1;
          return attempts === 1
            ? json(403, { code: "policy_acceptance_required", status: 403, title: "Falta aceptar los documentos" })
            : json(200, { accessToken: "token", expiresIn: 900 });
        }
      },
      { signedIn: false },
    );
    renderAt("/registro");

    await userEvent.click(await screen.findByRole("button", { name: "Continuar con Google" }));
    expect(await screen.findByText("Es la primera vez que entras con Google")).toBeInTheDocument();

    await userEvent.click(await screen.findByRole("button", { name: "Crear mi cuenta con Google" }));
    expect(screen.getByText("Acepta la política de datos y los términos para continuar.", { selector: "p" })).toBeInTheDocument();
    expect(googleCalls(calls)).toHaveLength(1);

    await userEvent.click(screen.getAllByRole("checkbox").at(-1)!);
    await userEvent.click(screen.getByRole("button", { name: "Crear mi cuenta con Google" }));

    expect(await screen.findByRole("heading", { name: "Hola, Laura" })).toBeInTheDocument();
    expect(await googleCalls(calls)[1].json()).toEqual({ idToken: "token-de-google", acceptedDocumentIds: [1, 2] });
  });

  it("explica cuando la cuenta está vinculada a otro Google", async () => {
    fakeGoogle();
    serve(
      (request) => {
        if (request.url.endsWith("/auth/google")) {
          return json(409, { code: "google_account_mismatch", status: 409, title: "Esta cuenta está vinculada a otra cuenta de Google", detail: "Entra con la cuenta de Google de siempre o con tu correo." });
        }
      },
      { signedIn: false },
    );
    renderAt("/ingresar");

    await userEvent.click(await screen.findByRole("button", { name: "Continuar con Google" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Esta cuenta está vinculada a otra cuenta de Google");
    expect(screen.getByRole("heading", { name: "Ingresar" })).toBeInTheDocument();
  });
});
