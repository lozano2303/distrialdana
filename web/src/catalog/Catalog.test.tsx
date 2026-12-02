import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";

import { json, renderAt, serve } from "../test/fakeServer";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

const API = "/api/v1/catalog";

const segment = (segmentId: number, name: string) => ({ segmentId, name, sortOrder: 0, isActive: true });
const confiteria = {
  lineId: 1,
  code: "confectionery",
  name: "Confitería",
  categories: [
    { categoryId: 10, name: "Galletería", sortOrder: 0, isActive: true, segments: [segment(100, "Galletas dulces"), segment(101, "Galletas saladas")] },
    { categoryId: 11, name: "Chocolatería", sortOrder: 1, isActive: true, segments: [segment(110, "Chocolatinas")] },
  ],
};
const comida = { lineId: 2, code: "food", name: "Comida", categories: [] };
const aseo = { lineId: 3, code: "cleaning", name: "Aseo", categories: [] };

const brand = (brandId: number, name: string) => ({ brandId, name, isActive: true });
const dulcera = { partnerId: 7, name: "Aliado Dulcero", code: null, lineId: 1, logoFileId: null, logoUrl: null, isActive: true, brands: [brand(70, "Marca Kiwi")] };
const granero = { partnerId: 8, name: "Aliado Granero", code: null, lineId: 2, logoFileId: null, logoUrl: null, isActive: true, brands: [brand(80, "Marca Trigo")] };

const summary = (n: number, extra: Partial<{ name: string; soldOut: boolean }> = {}) => ({
  productId: `0190a000-0000-7000-8000-${String(n).padStart(12, "0")}`,
  slug: `producto-${n}`,
  name: extra.name ?? `Producto ${n}`,
  brandName: "Marca Kiwi",
  partnerName: "Aliado Dulcero",
  mainImageUrl: null,
  soldOut: extra.soldOut ?? false,
  isActive: true,
});

const page = (items: unknown[], number: number, totalPages: number, totalElements = items.length) => ({
  items,
  page: { number, size: 20, totalElements, totalPages },
});

const detail = (availableBoxes?: number) => ({
  productId: "0190a000-0000-7000-8000-000000000001",
  slug: "galletas-de-avena",
  name: "Galletas de avena",
  commercialName: "Galletas de avena",
  description: "Galletas horneadas con avena.",
  brand: brand(70, "Marca Kiwi"),
  segmentId: 100,
  isActive: true,
  presentations: [
    {
      presentationId: "0190a000-0000-7000-8000-0000000000a1",
      reference: "REF-0001",
      shortName: "GALL AVENA X12",
      packaging: "Paquete de 12 unidades",
      unitsPerBox: 12,
      sortOrder: 0,
      soldOut: false,
      ...(availableBoxes === undefined ? {} : { availableBoxes }),
      isActive: true,
    },
    {
      presentationId: "0190a000-0000-7000-8000-0000000000a2",
      reference: "REF-0002",
      shortName: "GALL AVENA X24",
      packaging: null,
      unitsPerBox: 24,
      sortOrder: 1,
      soldOut: true,
      ...(availableBoxes === undefined ? {} : { availableBoxes: 0 }),
      isActive: true,
    },
  ],
  images: [],
});

/** Las rutas del catálogo; {@code products} responde la lista según la petición. */
function catalog(products: (url: URL) => Response = () => json(200, page([], 0, 0)), productDetail = detail()) {
  return (request: Request) => {
    const url = new URL(request.url);
    if (url.pathname === `${API}/lines`) return json(200, { items: url.searchParams.get("partnerId") ? [confiteria] : [confiteria, comida, aseo] });
    if (url.pathname === `${API}/partners`) {
      const lineId = url.searchParams.get("lineId");
      return json(200, { items: [dulcera, granero].filter((p) => !lineId || String(p.lineId) === lineId) });
    }
    if (url.pathname === `${API}/products`) return products(url);
    if (url.pathname === `${API}/product-pages/galletas-de-avena`) return json(200, productDetail);
    return undefined;
  };
}

describe("Catálogo público (HU-CAT-001 a 003)", () => {
  it("muestra los aliados de todas las líneas y filtra por línea", async () => {
    serve(catalog(), { signedIn: false });
    const router = renderAt("/catalogo");

    expect(await screen.findByRole("heading", { level: 1, name: "Catálogo" })).toBeInTheDocument();
    // El pie también lista aliados y líneas: se busca solo en el contenido de la página
    const main = within(screen.getByRole("main"));
    expect(await main.findByRole("link", { name: /Aliado Dulcero/ })).toHaveAttribute("href", "/aliados/7");
    expect(main.getByRole("link", { name: /Aliado Granero/ })).toBeInTheDocument();

    await userEvent.click(main.getByRole("link", { name: "Comida" }));
    expect(router.state.location.pathname).toBe("/catalogo/comida");
    expect(await main.findByRole("link", { name: /Aliado Granero/ })).toBeInTheDocument();
    expect(main.queryByRole("link", { name: /Aliado Dulcero/ })).not.toBeInTheDocument();
    expect(main.getByRole("link", { name: "Comida" })).toHaveAttribute("aria-current", "page");
  });

  it("una línea que no existe dice que no está", async () => {
    serve(catalog(), { signedIn: false });
    renderAt("/catalogo/ferreteria");
    expect(await screen.findByRole("heading", { name: "No encontramos esta página" })).toBeInTheDocument();
  });

  it("el catálogo de un aliado filtra por categoría y segmento y carga más productos", async () => {
    const calls = serve(
      catalog((url) => {
        if (url.searchParams.get("segmentId") === "101") return json(200, page([summary(50, { name: "Galletas saladas" })], 0, 1));
        if (url.searchParams.get("page") === "1") return json(200, page([summary(21)], 1, 2, 21));
        return json(200, page(Array.from({ length: 20 }, (_, i) => summary(i + 1, i === 1 ? { soldOut: true } : {})), 0, 2, 21));
      }),
      { signedIn: false },
    );
    renderAt("/aliados/7");

    expect(await screen.findByRole("heading", { level: 1, name: "Aliado Dulcero" })).toBeInTheDocument();
    const list = await screen.findByRole("list", { name: "Productos" });
    expect(within(list).getAllByRole("listitem")).toHaveLength(20);
    expect(within(within(list).getByRole("link", { name: /Producto 2\b/ })).getByText("Agotado")).toBeInTheDocument();
    expect(within(list).getByRole("link", { name: /Producto 1\b/ })).toHaveAttribute("href", "/producto/producto-1");
    expect(screen.getByText("21 productos")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Cargar más" }));
    expect(await within(list).findByRole("link", { name: /Producto 21/ })).toBeInTheDocument();
    expect(within(list).getAllByRole("listitem")).toHaveLength(21);
    expect(screen.queryByRole("button", { name: "Cargar más" })).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Galletería" }));
    await userEvent.click(await screen.findByRole("button", { name: "Galletas saladas" }));
    expect(await screen.findByRole("link", { name: /Galletas saladas/ })).toBeInTheDocument();
    const last = new URL(calls.filter((c) => new URL(c.url).pathname === `${API}/products`).at(-1)!.url);
    expect(Object.fromEntries(last.searchParams)).toMatchObject({ partnerId: "7", categoryId: "10", segmentId: "101" });
  });

  it("sin sesión, el detalle solo dice lo agotado e invita a ingresar", async () => {
    serve(catalog(), { signedIn: false });
    renderAt("/producto/galletas-de-avena");

    expect(await screen.findByRole("heading", { level: 1, name: "Galletas de avena" })).toBeInTheDocument();
    expect(await screen.findByText("Aliado Dulcero · Marca Kiwi")).toBeInTheDocument();
    const first = screen.getByRole("listitem", { name: /GALL AVENA X12/ });
    expect(within(first).getByText("Caja × 12 · Paquete de 12 unidades")).toBeInTheDocument();
    expect(within(first).queryByText(/disponibles/)).not.toBeInTheDocument();
    expect(within(screen.getByRole("listitem", { name: /GALL AVENA X24/ })).getByText("Agotado")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Ingresa para ver cuántas cajas hay" })).toHaveAttribute("href", "/ingresar");
    expect(within(screen.getByRole("main")).getByRole("link", { name: "Aliado Dulcero" })).toHaveAttribute("href", "/aliados/7");
  });

  it("con sesión, el detalle trae las cajas disponibles", async () => {
    serve(catalog(undefined, detail(18)));
    renderAt("/producto/galletas-de-avena");

    const first = await screen.findByRole("listitem", { name: /GALL AVENA X12/ });
    expect(within(first).getByText("18 cajas disponibles")).toBeInTheDocument();
    expect(within(screen.getByRole("listitem", { name: /GALL AVENA X24/ })).getByText("Agotado")).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Ingresa para ver cuántas cajas hay" })).not.toBeInTheDocument();
  });

  it("un producto que no existe lo dice", async () => {
    serve(catalog(), { signedIn: false });
    renderAt("/producto/no-existe");
    expect(await screen.findByRole("heading", { name: "No encontramos el producto" })).toBeInTheDocument();
  });

  it("busca desde el catálogo, con tildes o sin ellas, y dice cuando no hay nada", async () => {
    const calls = serve(
      catalog((url) =>
        url.searchParams.get("q") === "galletas avena" ? json(200, page([summary(1, { name: "Galletas de avena" })], 0, 1)) : json(200, page([], 0, 0)),
      ),
      { signedIn: false },
    );
    const router = renderAt("/catalogo");

    await userEvent.type(await screen.findByRole("searchbox", { name: "Buscar en el catálogo" }), "  galletas avena {Enter}");
    expect(router.state.location.pathname).toBe("/buscar");
    expect(router.state.location.search).toBe("?q=galletas+avena");
    expect(await screen.findByRole("link", { name: /Galletas de avena/ })).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 1, name: "Resultados para “galletas avena”" })).toBeInTheDocument();

    const box = screen.getByRole("searchbox", { name: "Buscar en el catálogo" });
    await userEvent.clear(box);
    await userEvent.type(box, "turrón{Enter}");
    expect(await screen.findByText(/No encontramos productos con “turrón”/)).toBeInTheDocument();
    const searched = calls.filter((c) => new URL(c.url).pathname === `${API}/products`).map((c) => new URL(c.url).searchParams.get("q"));
    expect(searched).toEqual(["galletas avena", "turrón"]);
  });

  it("la tecla / lleva a la caja de búsqueda", async () => {
    serve(catalog(), { signedIn: false });
    renderAt("/catalogo");
    const box = await screen.findByRole("searchbox", { name: "Buscar en el catálogo" });
    await userEvent.keyboard("/");
    expect(box).toHaveFocus();
  });

  it("si la API falla, lo dice", async () => {
    serve((request) => (new URL(request.url).pathname.startsWith(API) ? json(503, { code: "unavailable", status: 503, title: "El catálogo no responde" }) : undefined), {
      signedIn: false,
    });
    renderAt("/catalogo");
    expect(await screen.findByText("El catálogo no responde")).toBeInTheDocument();
  });

  it("el encabezado lleva al catálogo", async () => {
    serve(catalog(), { signedIn: false });
    renderAt("/");
    expect((await screen.findAllByRole("link", { name: "Catálogo" }))[0]).toHaveAttribute("href", "/catalogo");
  });
});
