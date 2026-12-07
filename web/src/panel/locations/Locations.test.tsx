import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

import { admin, json, renderAt, serve } from "../../test/fakeServer";

vi.mock("../../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

const API = "/api/v1/locations";
const pathOf = (request: Request) => new URL(request.url).pathname;

const neiva = { municipalityId: 1, daneCode: "41001", name: "Neiva", departmentName: "Huila", agencyId: 1, agencyName: "Agencia Centro" };
const pital = { municipalityId: 2, daneCode: "41548", name: "El Pital", departmentName: "Huila", agencyId: 2, agencyName: "Agencia Sur" };
const garzon = { municipalityId: 3, daneCode: "41298", name: "Garzón", departmentName: "Huila", agencyId: null, agencyName: null };

const centro = {
  agencyId: 1,
  name: "Agencia Centro",
  municipalityId: 1,
  municipalityName: "Neiva",
  isHeadquarters: true,
  isActive: true,
  coverage: [neiva],
};

const advisor = { ...admin, roles: ["sales_advisor"] };

/** Las rutas de ubicaciones que comparten las pruebas; el buscador responde según lo que se escribe. */
function locations(extra: (request: Request) => Response | undefined = () => undefined) {
  return (request: Request) => {
    const own = extra(request);
    if (own) return own;
    const url = new URL(request.url);
    if (url.pathname === `${API}/agencies`) return json(200, { items: [centro] });
    if (url.pathname === `${API}/agencies/1`) return json(200, centro, { ETag: '"a1"' });
    if (url.pathname === `${API}/agencies/1/staff`) return json(200, { items: [] });
    if (url.pathname === `${API}/municipalities`) {
      const q = (url.searchParams.get("q") ?? "").toLowerCase();
      const items = [neiva, pital, garzon].filter((m) => m.name.toLowerCase().normalize("NFD").replace(/\p{M}/gu, "").includes(q));
      return json(200, { items, page: { number: 0, size: 8, totalElements: items.length, totalPages: 1 } });
    }
  };
}

describe("Ubicaciones", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("un asesor consulta las agencias, pero no las cambia", async () => {
    serve(locations(), { me: advisor });
    renderAt("/panel/ubicaciones");

    expect(await screen.findByRole("link", { name: "Agencia Centro" })).toBeInTheDocument();
    expect(screen.getByRole("navigation", { name: "Secciones del panel" })).toHaveTextContent("Ubicaciones");
    expect(screen.queryByRole("link", { name: "Nueva agencia" })).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("link", { name: "Agencia Centro" }));
    expect(await screen.findByRole("heading", { name: "Agencia Centro" })).toBeInTheDocument();
    expect(screen.getByText("Neiva, Huila")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Guardar los cambios" })).not.toBeInTheDocument();
  });

  it("un asesor no entra a crear agencias", async () => {
    serve(locations(), { me: advisor });
    renderAt("/panel/ubicaciones/nueva");

    expect(await screen.findByRole("heading", { name: "No tienes acceso a esta sección" })).toBeInTheDocument();
  });

  it("dice qué agencia atiende un municipio, o que está fuera de cobertura", async () => {
    serve(locations(), { me: advisor });
    renderAt("/panel/ubicaciones");

    await userEvent.type(await screen.findByLabelText("Municipio"), "garzon");
    expect(await screen.findByText("Garzón, Huila")).toBeInTheDocument();
    expect(screen.getByText("Fuera de cobertura")).toBeInTheDocument();
  });

  it("muestra qué cambia antes de guardar la cobertura y la manda completa", async () => {
    const calls = serve(
      locations((request) => {
        if (request.method === "PUT") return json(204, null, { ETag: '"a2"' });
      }),
      { me: admin },
    );
    renderAt("/panel/ubicaciones/1");

    await userEvent.type(await screen.findByLabelText("Agregar un municipio"), "pital");
    expect(await screen.findByText(/hoy lo atiende Agencia Sur/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Agregar El Pital, Huila" }));
    await userEvent.click(screen.getByRole("button", { name: "Quitar Neiva, Huila" }));

    const summary = screen.getByRole("heading", { name: "Al guardar" }).parentElement!;
    expect(within(summary).getByText("El Pital pasa de Agencia Sur a Agencia Centro.")).toBeInTheDocument();
    expect(within(summary).getByText("Neiva queda fuera de cobertura.")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Guardar la cobertura" }));
    expect(await screen.findByText("Guardamos la cobertura.")).toBeInTheDocument();
    const put = calls.find((request) => request.method === "PUT");
    expect(pathOf(put!)).toBe(`${API}/agencies/1/coverage`);
    expect(put?.headers.get("If-Match")).toBe('"a1"');
    expect(await put?.json()).toEqual({ municipalityIds: [2] });
  });

  it("al crear, el nombre repetido se explica en su campo", async () => {
    const calls = serve(
      locations((request) => {
        if (request.method === "POST" && pathOf(request) === `${API}/agencies`) {
          return json(409, { code: "agency_name_taken", status: 409, title: "Ya hay una agencia con ese nombre", detail: "Elige otro nombre." });
        }
      }),
      { me: admin },
    );
    renderAt("/panel/ubicaciones/nueva");

    await userEvent.type(await screen.findByLabelText("Nombre"), "Agencia Centro");
    await userEvent.type(screen.getByLabelText("Municipio donde queda"), "garzon");
    await userEvent.click(await screen.findByRole("button", { name: "Elegir Garzón, Huila" }));
    expect(screen.getByText("Garzón")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Crear la agencia" }));

    expect(await screen.findByText("Elige otro nombre.")).toBeInTheDocument();
    expect(screen.getByLabelText("Nombre")).toHaveAttribute("aria-invalid", "true");
    const post = calls.find((request) => request.method === "POST" && pathOf(request) === `${API}/agencies`);
    expect(await post?.json()).toEqual({ name: "Agencia Centro", municipalityId: 3, isHeadquarters: false });
  });

  it("pide el nombre y el municipio antes de crear", async () => {
    const calls = serve(locations(), { me: admin });
    renderAt("/panel/ubicaciones/nueva");

    await userEvent.click(await screen.findByRole("button", { name: "Crear la agencia" }));

    expect(screen.getByText("Escribe el nombre de la agencia.")).toBeInTheDocument();
    expect(screen.getByText("Elige el municipio donde queda.")).toBeInTheDocument();
    expect(calls.some((request) => request.method === "POST" && pathOf(request) === `${API}/agencies`)).toBe(false);
  });

  it("el administrador asigna el personal de la agencia con su búsqueda de usuarios", async () => {
    const ana = { userId: "0190a000-0000-7000-8000-0000000000a1", email: "ana@example.com", firstName: "Ana", lastName: "Asesora", userType: "internal", status: "active", roles: ["sales_advisor"], lastLoginAt: null };
    const cliente = { ...ana, userId: "0190a000-0000-7000-8000-0000000000c1", email: "cliente@example.com", firstName: "Carla", lastName: "Cliente", userType: "customer", roles: ["customer"] };
    let staff: unknown[] = [{ userId: "0190a000-0000-7000-8000-0000000000b1", email: "beto@example.com", name: "Beto Cartera", roles: ["billing"] }];
    const calls = serve(
      locations((request) => {
        const url = new URL(request.url);
        if (url.pathname === `${API}/agencies/1/staff`) {
          if (request.method === "PUT") {
            staff = [];
            return json(204, null);
          }
          return json(200, { items: staff });
        }
        if (url.pathname === "/api/v1/security/users") {
          return json(200, { items: [ana, cliente], page: { number: 0, size: 20, totalElements: 2, totalPages: 1 } });
        }
        if (url.pathname === "/api/v1/security/roles") {
          return json(200, { items: [{ code: "sales_advisor", name: "Asesor comercial", userType: "internal" }, { code: "billing", name: "Cartera", userType: "internal" }] });
        }
      }),
      { me: admin },
    );
    renderAt("/panel/ubicaciones/1");

    const section = within(await screen.findByRole("region", { name: /Personal de la agencia/ }));
    expect(await section.findByText("Beto Cartera")).toBeInTheDocument();

    await userEvent.type(section.getByLabelText("Buscar personal por correo o nombre"), "ana");
    await userEvent.click(section.getByRole("button", { name: "Buscar" }));
    // Solo cuentas internas: el cliente no sale
    await userEvent.click(await section.findByRole("button", { name: "Agregar a Ana Asesora" }));
    expect(section.queryByText("cliente@example.com")).not.toBeInTheDocument();
    await userEvent.click(section.getByRole("button", { name: "Quitar a Beto Cartera" }));
    await userEvent.click(section.getByRole("button", { name: "Guardar el personal" }));

    expect(await section.findByText("Guardamos el personal de la agencia.")).toBeInTheDocument();
    const put = calls.find((request) => request.method === "PUT" && pathOf(request).endsWith("/staff"));
    expect(await put?.json()).toEqual({ userIds: [ana.userId] });
  });
});
