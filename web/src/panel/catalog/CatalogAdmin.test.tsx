import { focusManager } from "@tanstack/react-query";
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

const segment = (segmentId: number, name: string) => ({ segmentId, name, sortOrder: 0, isActive: true });
const confiteria = {
  lineId: 1,
  code: "confectionery",
  name: "Confitería",
  categories: [{ categoryId: 10, name: "Galletería", sortOrder: 0, isActive: true, segments: [segment(100, "Galletas dulces"), segment(101, "Galletas saladas")] }],
};
const dulcero = {
  partnerId: 7,
  name: "Aliado Dulcero",
  code: "ALI-007",
  lineId: 1,
  logoFileId: null,
  logoUrl: null,
  isActive: true,
  brands: [
    { brandId: 70, name: "Marca Kiwi", isActive: true },
    { brandId: 71, name: "Marca Vieja", isActive: false },
  ],
};

const PRODUCT_ID = "0190a000-0000-7000-8000-000000000001";
const presentation = (n: number, extra: Record<string, unknown> = {}) => ({
  presentationId: `0190a000-0000-7000-8000-0000000000a${n}`,
  reference: `REF-000${n}`,
  shortName: `GALL COCO X${n * 6}`,
  packaging: "Paquete",
  unitsPerBox: 12,
  sortOrder: n,
  soldOut: true,
  availableBoxes: 0,
  isActive: true,
  ...extra,
});
const product = (extra: Record<string, unknown> = {}) => ({
  productId: PRODUCT_ID,
  slug: "galletas-de-coco",
  name: "Galletas de coco",
  commercialName: "Galletas de coco",
  description: null,
  brand: { brandId: 70, name: "Marca Kiwi", isActive: true },
  segmentId: 100,
  isActive: true,
  presentations: [presentation(1)],
  images: [],
  ...extra,
});

const summary = (n: number, extra: Record<string, unknown> = {}) => ({
  productId: `0190a000-0000-7000-8000-00000000000${n}`,
  slug: `producto-${n}`,
  name: `Producto ${n}`,
  brandName: "Marca Kiwi",
  partnerName: "Aliado Dulcero",
  mainImageUrl: null,
  soldOut: false,
  isActive: true,
  ...extra,
});

/** Las rutas del catálogo con lo que necesitan las pruebas; {@code extra} responde primero. */
function catalog(extra: (request: Request) => Response | undefined = () => undefined) {
  return (request: Request) => {
    const own = extra(request);
    if (own) return own;
    const url = new URL(request.url);
    if (url.pathname === `${API}/lines`) return json(200, { items: [confiteria] });
    if (url.pathname === `${API}/partners`) return json(200, { items: [dulcero] });
    if (url.pathname === `${API}/products` && request.method === "GET") {
      const items = [summary(1), summary(2, { isActive: false })];
      return json(200, { items, page: { number: 0, size: 20, totalElements: 2, totalPages: 1 } });
    }
    if (url.pathname === `${API}/products/${PRODUCT_ID}` && request.method === "GET") return json(200, product(), { ETag: '"3"' });
    return undefined;
  };
}

const advisor = { ...admin, roles: ["sales_advisor"] };

describe("Panel del catálogo: productos", () => {
  it("solo el administrador ve la sección", async () => {
    serve(catalog(), { me: advisor });
    renderAt("/panel");
    const menu = await screen.findByRole("navigation", { name: "Secciones del panel" });
    expect(within(menu).queryByRole("link", { name: "Catálogo" })).not.toBeInTheDocument();
  });

  it("el administrador la ve en el menú", async () => {
    serve(catalog(), { me: admin });
    renderAt("/panel");
    const menu = await screen.findByRole("navigation", { name: "Secciones del panel" });
    expect(within(menu).getByRole("link", { name: "Catálogo" })).toHaveAttribute("href", "/panel/catalogo");
  });

  it("lista los productos con los inactivos y busca", async () => {
    const calls = serve(catalog(), { me: admin });
    renderAt("/panel/catalogo");

    const table = await screen.findByRole("table");
    const rows = within(table).getAllByRole("row");
    expect(within(rows[1]).getByRole("link", { name: "Producto 1" })).toHaveAttribute("href", `/panel/catalogo/productos/0190a000-0000-7000-8000-000000000001`);
    expect(within(rows[2]).getByText("Inactivo")).toBeInTheDocument();

    await userEvent.type(screen.getByRole("searchbox", { name: "Buscar productos" }), "coco{Enter}");
    await waitFor(() => {
      const last = calls.filter((c) => pathOf(c) === `${API}/products`).at(-1)!;
      expect(Object.fromEntries(new URL(last.url).searchParams)).toMatchObject({ includeInactive: "true", q: "coco" });
    });
  });

  it("crea un producto eligiendo marca y segmento, con el slug sacado del nombre", async () => {
    const calls = serve(
      catalog((request) => (pathOf(request) === `${API}/products` && request.method === "POST" ? json(201, product(), { ETag: '"0"' }) : undefined)),
      { me: admin },
    );
    const router = renderAt("/panel/catalogo/productos/nuevo");

    await screen.findByRole("option", { name: "Marca Kiwi" });
    await screen.findByRole("option", { name: "Galletas saladas" });
    await userEvent.selectOptions(screen.getByRole("combobox", { name: "Marca" }), "70");
    expect(within(screen.getByRole("combobox", { name: "Marca" })).queryByRole("option", { name: /Marca Vieja/ })).toHaveTextContent("(inactiva)");
    await userEvent.selectOptions(screen.getByRole("combobox", { name: "Segmento" }), "101");
    await userEvent.type(screen.getByRole("textbox", { name: "Nombre comercial" }), "Galletas de Coco Ñapa");
    expect(screen.getByRole("textbox", { name: "Dirección (slug)" })).toHaveValue("galletas-de-coco-napa");
    await userEvent.click(screen.getByRole("button", { name: "Crear el producto" }));

    await waitFor(() => expect(router.state.location.pathname).toBe(`/panel/catalogo/productos/${PRODUCT_ID}`));
    const post = calls.find((c) => pathOf(c) === `${API}/products` && c.method === "POST")!;
    expect(await post.json()).toEqual({ brandId: 70, segmentId: 101, commercialName: "Galletas de Coco Ñapa", slug: "galletas-de-coco-napa" });
  });

  it("guarda solo lo que cambió con If-Match, y tras un 412 recarga y avisa", async () => {
    let version = 3;
    const calls = serve(
      catalog((request) => {
        if (pathOf(request) === `${API}/products/${PRODUCT_ID}` && request.method === "PATCH") {
          return json(412, { code: "precondition_failed", status: 412, title: "Alguien cambió el producto" });
        }
        if (pathOf(request) === `${API}/products/${PRODUCT_ID}` && request.method === "GET") {
          return json(200, product({ name: `Galletas de coco v${version}`, commercialName: `Galletas de coco v${version}` }), { ETag: `"${version++}"` });
        }
        return undefined;
      }),
      { me: admin },
    );
    renderAt(`/panel/catalogo/productos/${PRODUCT_ID}`);

    const name = await screen.findByRole("textbox", { name: "Nombre comercial" });
    expect(name).toHaveValue("Galletas de coco v3");
    await userEvent.clear(name);
    await userEvent.type(name, "Galletas de coco y mora");
    await userEvent.click(screen.getByRole("button", { name: "Guardar los cambios" }));

    expect(await screen.findByText(/Alguien cambió este producto mientras lo editabas/)).toBeInTheDocument();
    const patch = calls.find((c) => c.method === "PATCH")!;
    expect(patch.headers.get("If-Match")).toBe('"3"');
    expect(await patch.json()).toEqual({ commercialName: "Galletas de coco y mora" });
    expect(await screen.findByRole("textbox", { name: "Nombre comercial" })).toHaveValue("Galletas de coco v4");
  });

  it("si otra pestaña guardó antes, al volver a esta y guardar avisa en vez de pisar el cambio", async () => {
    let version = 3;
    const calls = serve(
      catalog((request) => {
        if (pathOf(request) === `${API}/products/${PRODUCT_ID}` && request.method === "PATCH") {
          return request.headers.get("If-Match") === `"${version}"`
            ? json(200, product(), { ETag: `"${version + 1}"` })
            : json(412, { code: "precondition_failed", status: 412, title: "Alguien cambió el producto" });
        }
        if (pathOf(request) === `${API}/products/${PRODUCT_ID}` && request.method === "GET") {
          return json(200, product({ description: version > 3 ? "Cambio de la otra pestaña" : null }), { ETag: `"${version}"` });
        }
        return undefined;
      }),
      { me: admin },
    );
    renderAt(`/panel/catalogo/productos/${PRODUCT_ID}`);

    const name = await screen.findByRole("textbox", { name: "Nombre comercial" });
    await userEvent.clear(name);
    await userEvent.type(name, "Galletas de coco y mora");
    // La otra pestaña guarda; esta vuelve a tener el foco
    version = 4;
    focusManager.setFocused(false);
    focusManager.setFocused(true);
    await new Promise((resolve) => setTimeout(resolve, 50));
    focusManager.setFocused(undefined);
    await userEvent.click(screen.getByRole("button", { name: "Guardar los cambios" }));

    expect(await screen.findByText(/Alguien cambió este producto mientras lo editabas/)).toBeInTheDocument();
    const patch = calls.find((c) => c.method === "PATCH")!;
    expect(patch.headers.get("If-Match")).toBe('"3"');
  });

  it("agrega una presentación y desactiva otra, cada una con la versión que dejó la anterior", async () => {
    const calls = serve(
      catalog((request) => {
        if (pathOf(request) === `${API}/products/${PRODUCT_ID}/presentations`) return json(201, presentation(2), { ETag: '"4"' });
        if (pathOf(request).startsWith(`${API}/presentations/`)) return json(200, presentation(1, { isActive: false }), { ETag: '"5"' });
        return undefined;
      }),
      { me: admin },
    );
    renderAt(`/panel/catalogo/productos/${PRODUCT_ID}`);

    const section = await screen.findByRole("region", { name: "Presentaciones" });
    expect(within(section).getByText("Sin stock hasta que lo traiga el ERP", { exact: false })).toBeInTheDocument();
    await userEvent.type(within(section).getByRole("textbox", { name: "Referencia" }), "REF-0002");
    await userEvent.type(within(section).getByRole("textbox", { name: "Nombre corto" }), "GALL COCO X12");
    await userEvent.clear(within(section).getByRole("spinbutton", { name: "Unidades por caja" }));
    await userEvent.type(within(section).getByRole("spinbutton", { name: "Unidades por caja" }), "24");
    await userEvent.click(within(section).getByRole("button", { name: "Agregar la presentación" }));
    expect(await within(section).findByText("GALL COCO X12")).toBeInTheDocument();

    await userEvent.click(within(section).getByRole("button", { name: "Desactivar GALL COCO X6" }));
    await waitFor(() => expect(calls.some((c) => c.method === "PATCH")).toBe(true));

    const post = calls.find((c) => pathOf(c).endsWith("/presentations"))!;
    expect(post.headers.get("If-Match")).toBe('"3"');
    expect(await post.json()).toEqual({ reference: "REF-0002", shortName: "GALL COCO X12", unitsPerBox: 24, sortOrder: 2 });
    const patch = calls.find((c) => c.method === "PATCH")!;
    expect(patch.headers.get("If-Match")).toBe('"4"');
    expect(await patch.json()).toEqual({ isActive: false });
  });

  it("desactiva el producto solo después de confirmar", async () => {
    const calls = serve(
      catalog((request) => (pathOf(request).endsWith("/deactivate") ? new Response(null, { status: 204, headers: { ETag: '"4"' } }) : undefined)),
      { me: admin },
    );
    renderAt(`/panel/catalogo/productos/${PRODUCT_ID}`);

    await userEvent.click(await screen.findByRole("button", { name: "Desactivar el producto" }));
    expect(screen.getByText(/Sale del catálogo público/)).toBeInTheDocument();
    expect(calls.some((c) => pathOf(c).endsWith("/deactivate"))).toBe(false);
    await userEvent.click(screen.getByRole("button", { name: "Sí, desactivarlo" }));

    await waitFor(() => expect(calls.some((c) => pathOf(c).endsWith("/deactivate"))).toBe(true));
    expect(calls.find((c) => pathOf(c).endsWith("/deactivate"))!.headers.get("If-Match")).toBe('"3"');
  });

  it("sube una imagen convertida a WebP y la asocia al producto", async () => {
    const fileId = "0190a000-0000-7000-8000-0000000000f1";
    const calls = serve(
      catalog((request) => {
        if (pathOf(request) === `${FILES}/uploads`) {
          return json(201, { fileId, category: "catalog_image", originalName: "coco.webp", attached: false, createdAt: "2026-12-01T00:00:00Z", publicUrl: "https://cdn/coco.webp" });
        }
        if (pathOf(request) === `${API}/products/${PRODUCT_ID}/images`) {
          return json(201, { imageId: 9, fileId, presentationId: null, url: "https://cdn/coco.webp", sortOrder: 0 });
        }
        return undefined;
      }),
      { me: admin },
    );
    renderAt(`/panel/catalogo/productos/${PRODUCT_ID}`);

    const section = await screen.findByRole("region", { name: "Imágenes" });
    await userEvent.upload(within(section).getByLabelText("Imagen (PNG, JPG o WebP)"), new File(["png"], "coco.png", { type: "image/png" }));
    await userEvent.click(within(section).getByRole("button", { name: "Subir la imagen" }));

    expect(await within(section).findByRole("img", { name: "Imagen principal" })).toHaveAttribute("src", "https://cdn/coco.webp");
    const upload = calls.find((c) => pathOf(c) === `${FILES}/uploads`)!;
    // Se lee como texto: el lector de multipart de Node no se lleva con el File de jsdom
    const body = await upload.text();
    expect(body).toMatch(/name="category"\r\n\r\ncatalog_image/);
    // El nombre del archivo se pierde entre el File de jsdom y el FormData de Node; en el navegador llega coco.webp
    expect(body).toMatch(/name="file"; filename="[^"]*"\r\nContent-Type: image\/webp/);
    const attach = calls.find((c) => pathOf(c).endsWith("/images"))!;
    expect(await attach.json()).toEqual({ fileId, sortOrder: 0 });
  });
});
