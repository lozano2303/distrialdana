import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";

import { admin, json, renderAt, serve } from "../../test/fakeServer";

vi.mock("../../notifications/useRealtime", () => ({ useRealtime: () => "off" }));
// jsdom no dibuja en un canvas: la conversión a WebP se prueba en el navegador
vi.mock("./webp", () => ({
  ImageConversionError: class extends Error {},
  toWebp: vi.fn(async (file: File) => new File([file], file.name.replace(/\.\w+$/, ".webp"), { type: "image/webp" })),
}));

const API = "/api/v1/catalog";
const FILES = "/api/v1/files";
const pathOf = (request: Request) => new URL(request.url).pathname;
const LOGO_ID = "0190a000-0000-7000-8000-0000000000f2";

const segment = (segmentId: number, name: string, sortOrder: number, isActive = true) => ({ segmentId, name, sortOrder, isActive });
const confiteria = {
  lineId: 1,
  code: "confectionery",
  name: "Confitería",
  categories: [
    { categoryId: 10, name: "Galletería", sortOrder: 0, isActive: true, segments: [segment(100, "Galletas dulces", 0), segment(101, "Galletas saladas", 1)] },
  ],
};
const comida = { lineId: 2, code: "food", name: "Comida", categories: [] };
const aseo = { lineId: 3, code: "cleaning", name: "Aseo", categories: [] };

const dulcero = {
  partnerId: 7,
  name: "Aliado Dulcero",
  code: "ALI-007",
  lineId: 1,
  logoFileId: null,
  logoUrl: null,
  description: null,
  isActive: true,
  brands: [
    { brandId: 70, name: "Marca Kiwi", isActive: true },
    { brandId: 71, name: "Marca Vieja", isActive: false },
  ],
};
const granero = { partnerId: 8, name: "Aliado Granero", code: null, lineId: 2, logoFileId: null, logoUrl: null, isActive: false, brands: [] };

/** Las rutas que comparten las pruebas; {@code extra} responde primero. */
function catalog(extra: (request: Request) => Response | undefined = () => undefined) {
  return (request: Request) => {
    const own = extra(request);
    if (own) return own;
    const path = pathOf(request);
    if (path === `${API}/lines`) return json(200, { items: [confiteria, comida, aseo] });
    if (path === `${API}/partners` && request.method === "GET") return json(200, { items: [dulcero, granero] });
    return undefined;
  };
}

const bodyOf = async (calls: Request[], method: string, path: string) => {
  const call = calls.find((c) => c.method === method && pathOf(c) === path);
  expect(call, `${method} ${path}`).toBeDefined();
  return call!.json();
};

describe("Panel del catálogo: aliados, marcas y clasificación", () => {
  it("las pestañas llevan a productos, aliados y clasificación", async () => {
    serve(catalog(), { me: admin });
    renderAt("/panel/catalogo/aliados");
    const tabs = await screen.findByRole("navigation", { name: "Secciones del catálogo" });
    expect(within(tabs).getByRole("link", { name: "Productos" })).toHaveAttribute("href", "/panel/catalogo");
    expect(within(tabs).getByRole("link", { name: "Aliados y marcas" })).toHaveAttribute("aria-current", "page");
    expect(within(tabs).getByRole("link", { name: "Clasificación" })).toHaveAttribute("href", "/panel/catalogo/clasificacion");
  });

  it("muestra los aliados por línea, también los inactivos", async () => {
    serve(catalog(), { me: admin });
    renderAt("/panel/catalogo/aliados");
    const confi = await screen.findByRole("region", { name: "Confitería" });
    expect(within(confi).getByRole("heading", { name: "Aliado Dulcero" })).toBeInTheDocument();
    const food = screen.getByRole("region", { name: "Comida" });
    expect(within(food).getByText("Inactivo")).toBeInTheDocument();
  });

  it("crea un aliado con su logo convertido a WebP", async () => {
    const calls = serve(
      catalog((request) => {
        if (pathOf(request) === `${FILES}/uploads`) {
          return json(201, { fileId: LOGO_ID, category: "catalog_image", originalName: "logo.webp", attached: false, createdAt: "2026-12-02T00:00:00Z" });
        }
        if (pathOf(request) === `${API}/partners` && request.method === "POST") return json(201, { ...granero, partnerId: 9, name: "Aliado Nuevo", isActive: true });
        return undefined;
      }),
      { me: admin },
    );
    renderAt("/panel/catalogo/aliados");

    const form = await screen.findByRole("form", { name: "Nuevo aliado" });
    await userEvent.type(within(form).getByRole("textbox", { name: "Nombre" }), "Aliado Nuevo");
    await userEvent.selectOptions(within(form).getByRole("combobox", { name: "Línea" }), "2");
    await userEvent.type(within(form).getByRole("textbox", { name: "Código (opcional)" }), "ALI-009");
    await userEvent.type(within(form).getByRole("textbox", { name: "Descripción (opcional)" }), "  Granos y salsas para la tienda.  ");
    await userEvent.upload(within(form).getByLabelText("Logo (opcional)"), new File(["png"], "logo.png", { type: "image/png" }));
    await userEvent.click(within(form).getByRole("button", { name: "Crear el aliado" }));

    expect(await screen.findByText("Creamos el aliado Aliado Nuevo.")).toBeInTheDocument();
    expect(await bodyOf(calls, "POST", `${API}/partners`)).toEqual({
      name: "Aliado Nuevo",
      lineId: 2,
      code: "ALI-009",
      description: "Granos y salsas para la tienda.",
      logoFileId: LOGO_ID,
    });
  });

  it("cambia un aliado solo en lo que cambió y explica el nombre repetido", async () => {
    let attempt = 0;
    const calls = serve(
      catalog((request) => {
        if (request.method === "PATCH" && pathOf(request) === `${API}/partners/7`) {
          attempt++;
          return attempt === 1
            ? json(409, { code: "partner_name_taken", status: 409, title: "Ese aliado ya existe", detail: "Ya hay un aliado llamado \"Aliado Granero\"." })
            : json(200, { ...dulcero, name: "Aliado Dulce", isActive: false });
        }
        return undefined;
      }),
      { me: admin },
    );
    renderAt("/panel/catalogo/aliados");

    await userEvent.click(await screen.findByRole("button", { name: "Editar Aliado Dulcero" }));
    const form = screen.getByRole("form", { name: "Editar Aliado Dulcero" });
    const name = within(form).getByRole("textbox", { name: "Nombre" });
    await userEvent.clear(name);
    await userEvent.type(name, "Aliado Granero");
    await userEvent.click(within(form).getByRole("button", { name: "Guardar los cambios" }));
    expect(await within(form).findByText("Ya hay un aliado llamado \"Aliado Granero\".")).toBeInTheDocument();

    await userEvent.clear(name);
    await userEvent.type(name, "Aliado Dulce");
    await userEvent.type(within(form).getByRole("textbox", { name: "Descripción (opcional)" }), "Dulces de barrio.");
    await userEvent.click(within(form).getByRole("checkbox", { name: "Activo" }));
    await userEvent.click(within(form).getByRole("button", { name: "Guardar los cambios" }));
    await waitFor(() => expect(screen.queryByRole("form", { name: "Editar Aliado Dulcero" })).not.toBeInTheDocument());
    const patches = calls.filter((c) => c.method === "PATCH");
    expect(await patches[1].json()).toEqual({ name: "Aliado Dulce", description: "Dulces de barrio.", isActive: false });
  });

  it("agrega una marca y desactiva o activa las que hay", async () => {
    const calls = serve(
      catalog((request) => {
        if (request.method === "POST" && pathOf(request) === `${API}/partners/7/brands`) return json(201, { brandId: 72, name: "Marca Mora", isActive: true });
        if (request.method === "PATCH" && pathOf(request).startsWith(`${API}/brands/`)) return json(200, { brandId: 70, name: "Marca Kiwi", isActive: false });
        return undefined;
      }),
      { me: admin },
    );
    renderAt("/panel/catalogo/aliados");

    const card = await screen.findByRole("article", { name: "Aliado Dulcero" });
    await userEvent.type(within(card).getByRole("textbox", { name: "Nueva marca" }), "Marca Mora");
    await userEvent.click(within(card).getByRole("button", { name: "Agregar la marca" }));
    await userEvent.click(within(card).getByRole("button", { name: "Desactivar Marca Kiwi" }));
    await userEvent.click(within(card).getByRole("button", { name: "Activar Marca Vieja" }));

    await waitFor(() => expect(calls.filter((c) => c.method === "PATCH")).toHaveLength(2));
    expect(await bodyOf(calls, "POST", `${API}/partners/7/brands`)).toEqual({ name: "Marca Mora" });
    expect(await bodyOf(calls, "PATCH", `${API}/brands/70`)).toEqual({ isActive: false });
    expect(await bodyOf(calls, "PATCH", `${API}/brands/71`)).toEqual({ isActive: true });
  });

  it("arma la clasificación: categorías y segmentos nuevos, renombrar y desactivar", async () => {
    const calls = serve(
      catalog((request) => {
        const path = pathOf(request);
        if (request.method === "POST" && path === `${API}/categories`) return json(201, { categoryId: 11, name: "Chocolatería", sortOrder: 1, isActive: true, segments: [] });
        if (request.method === "POST" && path === `${API}/categories/10/segments`) return json(201, segment(102, "Galletas rellenas", 2));
        if (request.method === "PATCH" && path === `${API}/segments/101`) return json(200, segment(101, "Galletas de sal", 1));
        if (request.method === "PATCH" && path === `${API}/categories/10`) return json(200, { ...confiteria.categories[0], isActive: false });
        return undefined;
      }),
      { me: admin },
    );
    renderAt("/panel/catalogo/clasificacion");

    const line = await screen.findByRole("region", { name: "Confitería" });
    await userEvent.type(within(line).getByRole("textbox", { name: "Nueva categoría" }), "Chocolatería");
    await userEvent.click(within(line).getByRole("button", { name: "Agregar la categoría" }));

    const category = within(line).getByRole("article", { name: "Galletería" });
    await userEvent.type(within(category).getByRole("textbox", { name: "Nuevo segmento" }), "Galletas rellenas");
    await userEvent.click(within(category).getByRole("button", { name: "Agregar el segmento" }));

    await userEvent.click(within(category).getByRole("button", { name: "Editar Galletas saladas" }));
    const segmentForm = within(category).getByRole("form", { name: "Editar Galletas saladas" });
    await userEvent.clear(within(segmentForm).getByRole("textbox", { name: "Nombre" }));
    await userEvent.type(within(segmentForm).getByRole("textbox", { name: "Nombre" }), "Galletas de sal");
    await userEvent.click(within(segmentForm).getByRole("button", { name: "Guardar" }));

    await userEvent.click(within(category).getByRole("button", { name: "Editar Galletería" }));
    const categoryForm = within(category).getByRole("form", { name: "Editar Galletería" });
    await userEvent.click(within(categoryForm).getByRole("checkbox", { name: "Activa" }));
    await userEvent.click(within(categoryForm).getByRole("button", { name: "Guardar" }));

    await waitFor(() => expect(calls.filter((c) => c.method === "PATCH")).toHaveLength(2));
    expect(await bodyOf(calls, "POST", `${API}/categories`)).toEqual({ lineId: 1, name: "Chocolatería", sortOrder: 1 });
    expect(await bodyOf(calls, "POST", `${API}/categories/10/segments`)).toEqual({ name: "Galletas rellenas", sortOrder: 2 });
    expect(await bodyOf(calls, "PATCH", `${API}/segments/101`)).toEqual({ name: "Galletas de sal" });
    expect(await bodyOf(calls, "PATCH", `${API}/categories/10`)).toEqual({ isActive: false });
  });
});
