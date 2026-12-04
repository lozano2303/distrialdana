import { fireEvent, screen, waitFor, within } from "@testing-library/react-native";

import { json, pathOf, serve, renderApp } from "../fakeServer";

// El catálogo con internet (HU-CAT-004, HU-CAT-003): aliado → segmento → producto y buscar. Nunca se ve un precio ni
// el stock, aunque la API mande las cajas disponibles por tener sesión.

const partners = {
  items: [
    { partnerId: 1, name: "Aliado A", code: null, lineId: 1, logoFileId: null, logoUrl: null, isActive: true, brands: [] },
    { partnerId: 2, name: "Aliado B", code: null, lineId: 2, logoFileId: null, logoUrl: null, isActive: true, brands: [] },
  ],
};

const lines = {
  items: [
    {
      lineId: 1,
      code: "confectionery",
      name: "Confitería",
      categories: [
        {
          categoryId: 10,
          name: "Galletería",
          isActive: true,
          segments: [
            { segmentId: 100, name: "Galletas", isActive: true },
            { segmentId: 101, name: "Pasabocas", isActive: true },
          ],
        },
      ],
    },
  ],
};

const summary = (name: string, slug: string, presentationCount = 1) => ({
  productId: `0190a000-0000-7000-8000-${slug.length.toString().padStart(12, "0")}`,
  slug,
  name,
  brandName: "Marca B",
  partnerName: "Aliado A",
  mainImageUrl: null,
  presentationCount,
  soldOut: true,
  isActive: true,
});

const page = (items: unknown[]) => ({ items, page: { number: 0, size: 20, totalElements: items.length, totalPages: 1 } });

const product = {
  productId: "0190a000-0000-7000-8000-000000000123",
  slug: "galletas-de-avena",
  name: "Galletas de avena",
  commercialName: "Galletas de avena",
  description: "Galletas horneadas con avena.",
  brand: { brandId: 5, name: "Marca B", isActive: true },
  segmentId: 100,
  isActive: true,
  images: [
    { imageId: 1, fileId: "0190a000-0000-7000-8000-0000000000f1", presentationId: null, url: "https://cdn.example.com/general.webp", sortOrder: 1 },
    {
      imageId: 2,
      fileId: "0190a000-0000-7000-8000-0000000000f2",
      presentationId: "0190a000-0000-7000-8000-000000000201",
      url: "https://cdn.example.com/24.webp",
      sortOrder: 2,
    },
  ],
  presentations: [
    {
      presentationId: "0190a000-0000-7000-8000-000000000200",
      reference: "REF-0001",
      shortName: "Galletas avena 12 × 30 g",
      packaging: "Bolsa de 12 unidades",
      unitsPerBox: 12,
      soldOut: false,
      availableBoxes: 37,
      isActive: true,
    },
    {
      presentationId: "0190a000-0000-7000-8000-000000000201",
      reference: "REF-0002",
      shortName: "Galletas avena 24 × 30 g",
      packaging: null,
      unitsPerBox: 24,
      soldOut: true,
      availableBoxes: 0,
      isActive: true,
    },
  ],
};

/** Desplaza una lista hasta `y`, como lo haría el dedo. */
function scroll(list: ReturnType<typeof screen.getByTestId>, y: number) {
  return fireEvent.scroll(list, {
    nativeEvent: { contentOffset: { y }, contentSize: { height: 2000 }, layoutMeasurement: { height: 600 } },
  });
}

function catalogServer(products = page([summary("Galletas de avena", "galletas-de-avena")]), detail: unknown = product) {
  return serve((request) => {
    const path = pathOf(request);
    if (path.endsWith("/catalog/partners")) return json(200, partners);
    if (path.endsWith("/catalog/lines")) return json(200, lines);
    if (path.endsWith("/catalog/products")) return json(200, products);
    if (path.endsWith("/product-pages/galletas-de-avena")) return json(200, detail);
    return undefined;
  });
}

describe("catálogo", () => {
  it("muestra los aliados", async () => {
    await catalogServer();

    await renderApp("/");

    expect(await screen.findByText("Aliado A")).toBeTruthy();
    expect(screen.getByText("Aliado B")).toBeTruthy();
  });

  it("del aliado pasa a sus segmentos y filtra los productos por segmento", async () => {
    const calls = await catalogServer();
    await renderApp("/");

    await fireEvent.press(await screen.findByText("Aliado A"));
    await fireEvent.press(await screen.findByRole("button", { name: "Pasabocas" }));

    await waitFor(() => {
      const query = calls
        .filter((request) => pathOf(request).endsWith("/catalog/products"))
        .map((request) => new URL(request.url).searchParams);
      expect(query.some((params) => params.get("partnerId") === "1" && params.get("segmentId") === "101")).toBe(true);
    });
    const lineCall = calls.find((request) => pathOf(request).endsWith("/catalog/lines"))!;
    expect(new URL(lineCall.url).searchParams.get("partnerId")).toBe("1");
  });

  it("el detalle muestra las presentaciones sin precio y sin stock", async () => {
    await catalogServer();

    await renderApp("/catalog/product/galletas-de-avena");

    expect(await screen.findByText("Presentaciones disponibles (2)")).toBeTruthy();
    const info = within(screen.getByLabelText("Información adicional"));
    expect(info.getByText("Galletas avena 12 × 30 g")).toBeTruthy();
    expect(info.getByText("REF-0001")).toBeTruthy();
    expect(info.getByText("Bolsa de 12 unidades")).toBeTruthy();
    expect(info.getByText("Caja × 12")).toBeTruthy();
    expect(screen.queryByText(/\$/)).toBeNull();
    expect(screen.queryByText(/37/)).toBeNull();
    expect(screen.queryByText(/agotad|cajas disponibles/i)).toBeNull();
  });

  it("al escoger otra presentación cambian la imagen y la información", async () => {
    await catalogServer();
    await renderApp("/catalog/product/galletas-de-avena");

    const first = await screen.findByRole("radio", { name: /Galletas avena 12 × 30 g/ });
    expect(first.props.accessibilityState).toMatchObject({ checked: true });
    // Sin imagen propia, la del producto
    expect(screen.getByLabelText("Imagen de Galletas avena 12 × 30 g").props.source).toEqual({ uri: "https://cdn.example.com/general.webp" });

    await fireEvent.press(screen.getByRole("radio", { name: /Galletas avena 24 × 30 g/ }));

    expect(screen.getByRole("radio", { name: /Galletas avena 24 × 30 g/ }).props.accessibilityState).toMatchObject({ checked: true });
    expect(screen.getByRole("radio", { name: /Galletas avena 12 × 30 g/ }).props.accessibilityState).toMatchObject({ checked: false });
    expect(screen.getByLabelText("Imagen de Galletas avena 24 × 30 g").props.source).toEqual({ uri: "https://cdn.example.com/24.webp" });
    const info = within(screen.getByLabelText("Información adicional"));
    expect(info.getByText("REF-0002")).toBeTruthy();
    expect(info.getByText("Caja × 24")).toBeTruthy();
    // Sin empaque, no sale la fila
    expect(info.queryByText("Empaque")).toBeNull();
  });

  it("con una sola presentación no hay selector, solo la información", async () => {
    await catalogServer(undefined, { ...product, presentations: [product.presentations[0]] });
    await renderApp("/catalog/product/galletas-de-avena");

    expect(await screen.findByLabelText("Información adicional")).toBeTruthy();
    expect(screen.queryByText(/Presentaciones disponibles/)).toBeNull();
    expect(screen.queryByRole("radio")).toBeNull();
  });

  it("la tarjeta dice cuántas presentaciones hay cuando son varias", async () => {
    await catalogServer(page([summary("Galletas de avena", "galletas-de-avena", 3), summary("Chicles", "chicles")]));
    await renderApp("/catalog/partner/1");

    expect(await screen.findByText("Galletas de avena")).toBeTruthy();
    expect(screen.getByText("3 presentaciones")).toBeTruthy();
    expect(screen.queryByText(/1 presentaci/)).toBeNull();
  });

  it("el buscador y el título se van con la lista de aliados", async () => {
    await catalogServer();
    await renderApp("/");

    const list = await screen.findByTestId("partner-list");

    expect(within(list).getByText("Buscar en todo el catálogo…")).toBeTruthy();
    expect(within(list).getByText("Aliados")).toBeTruthy();
  });

  it("los segmentos van arriba de los productos y se van con ellos al bajar", async () => {
    await catalogServer();
    await renderApp("/catalog/partner/1");
    const list = await screen.findByTestId("product-list");

    // Dentro de la lista, no encima: no tapan las tarjetas
    expect(within(list).getByRole("button", { name: "Todos" })).toBeTruthy();
    expect(await within(list).findByText("Galletas de avena")).toBeTruthy();
  });

  it("al bajar, los segmentos quedan en una barra lateral que se cierra al escoger", async () => {
    const calls = await catalogServer();
    await renderApp("/catalog/partner/1");
    const list = await screen.findByTestId("product-list");
    // Arriba no hay pestaña: están los segmentos a la vista
    expect(screen.queryByRole("button", { name: /^Segmentos/ })).toBeNull();

    await scroll(list, 400);
    // La pestaña dice en qué segmento estás
    await fireEvent.press(await screen.findByRole("button", { name: "Segmentos, ahora Todos" }));
    const panel = await screen.findByTestId("segment-panel");
    await fireEvent.press(within(panel).getByRole("button", { name: "Pasabocas" }));

    await waitFor(() => expect(screen.queryByTestId("segment-panel")).toBeNull());
    await waitFor(() => {
      const filtered = calls.filter((request) => new URL(request.url).searchParams.get("segmentId") === "101");
      expect(filtered.length).toBeGreaterThan(0);
    });
  });

  it("subir un poco no trae la fila ni cierra la barra lateral; arriba del todo, sí", async () => {
    await catalogServer();
    await renderApp("/catalog/partner/1");
    const list = await screen.findByTestId("product-list");

    await scroll(list, 900);
    await fireEvent.press(await screen.findByRole("button", { name: /^Segmentos/ }));
    expect(await screen.findByTestId("segment-panel")).toBeTruthy();
    // Un rebote al final de la lista, o subir un poco
    await scroll(list, 850);
    expect(screen.getByTestId("segment-panel")).toBeTruthy();
    expect(screen.getByRole("button", { name: /^Segmentos/ })).toBeTruthy();

    await scroll(list, 0);
    await waitFor(() => expect(screen.queryByRole("button", { name: /^Segmentos/ })).toBeNull());
    // La barra lateral sale deslizándose y luego se desmonta
    await waitFor(() => expect(screen.queryByTestId("segment-panel")).toBeNull());
  });

  it("las tarjetas de producto no dicen si está agotado", async () => {
    await catalogServer();
    await renderApp("/catalog/partner/1");

    expect(await screen.findByText("Galletas de avena")).toBeTruthy();
    expect(screen.queryByText(/agotad/i)).toBeNull();
  });
});

describe("buscar", () => {
  it("busca en todos los aliados a la vez", async () => {
    const calls = await catalogServer();
    await renderApp("/catalog/search");

    await fireEvent.changeText(await screen.findByLabelText("Buscar en el catálogo"), "avena");

    expect(await screen.findByText("Galletas de avena")).toBeTruthy();
    const search = calls.find((request) => new URL(request.url).searchParams.get("q") === "avena")!;
    expect(new URL(search.url).searchParams.has("partnerId")).toBe(false);
  });

  it("sin coincidencias lo dice claro", async () => {
    await catalogServer(page([]));
    await renderApp("/catalog/search");

    await fireEvent.changeText(await screen.findByLabelText("Buscar en el catálogo"), "zzz");

    expect(await screen.findByText("No encontramos productos con “zzz”.")).toBeTruthy();
  });
});
