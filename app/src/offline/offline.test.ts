import { savedImages, testDevice, type TestDevice } from "../test/offlineDevice";
import { localCatalog } from "./read";
import { CATALOG, catalogState, syncCatalog, type CatalogServer, type Change, type FileChange, type Progress } from "./sync";

// El catálogo sin internet (HU-CAT-005, ADR-009): la tablet baja los cambios a catalog-next.db, los aplica y al final
// la pone en el lugar de catalog.db. Si se corta, sigue desde donde quedó.

const PRODUCT = "0190a000-0000-7000-8000-000000000001";
const OTHER = "0190a000-0000-7000-8000-000000000002";
const PRES = "0190a000-0000-7000-8000-0000000000a1";
const IMG_FILE = "0190a000-0000-7000-8000-0000000000f1";
const LOGO_FILE = "0190a000-0000-7000-8000-0000000000f2";
const LOOSE_FILE = "0190a000-0000-7000-8000-0000000000f3";

const at = (minute: number) => `2026-12-04T10:${String(minute).padStart(2, "0")}:00Z`;
const up = (entity: Change["entity"], id: string | number, data: Record<string, unknown>, minute = 0): Change => ({
  entity,
  id: String(id),
  action: "upsert",
  data,
  changedAt: at(minute),
});
const gone = (entity: Change["entity"], id: string | number, minute = 0): Change => ({
  entity,
  id: String(id),
  action: "remove",
  data: null,
  changedAt: at(minute),
});

const firstDownload: Change[] = [
  up("line", 1, { lineId: 1, code: "food", name: "Comida", sortOrder: 2 }),
  up("category", 10, { categoryId: 10, lineId: 1, name: "Enlatados", sortOrder: 1 }),
  up("segment", 100, { segmentId: 100, categoryId: 10, name: "Atún", sortOrder: 1 }),
  up("segment", 101, { segmentId: 101, categoryId: 10, name: "Sardinas", sortOrder: 2 }),
  up("partner", 5, { partnerId: 5, lineId: 1, code: "ALI-005", name: "Aliado Mar", logoFileId: LOGO_FILE, sortOrder: 1 }),
  up("brand", 50, { brandId: 50, partnerId: 5, name: "Marca Ñandú" }),
  up("product", PRODUCT, {
    productId: PRODUCT,
    brandId: 50,
    segmentId: 100,
    slug: "atun-en-aceite",
    name: "Atún en aceite",
    description: "Lomitos en aceite de oliva.",
  }),
  up("presentation", PRES, {
    presentationId: PRES,
    productId: PRODUCT,
    reference: "REF-0101",
    shortName: "ATUN ACEITE 170G",
    packaging: "Lata de 170 g",
    unitsPerBox: 48,
    sortOrder: 1,
  }),
  up("product_image", 900, { imageId: 900, productId: PRODUCT, presentationId: null, fileId: IMG_FILE, sortOrder: 1 }),
  // Un producto sin presentaciones no se muestra
  up("product", OTHER, { productId: OTHER, brandId: 50, segmentId: 101, slug: "sardinas", name: "Sardinas", description: null }),
];

const file = (fileId: string, hash: string, action: FileChange["action"] = "created"): FileChange => ({
  fileId,
  action,
  contentHash: action === "removed" ? null : hash,
  publicUrl: action === "removed" ? null : `https://cdn.example.com/${fileId}/${hash}.webp`,
  versionNumber: 1,
  changedAt: at(0),
});

/** Un servidor en memoria: responde de a {@code size}, con cursor, como la API. */
function fakeServer(size = 3) {
  const state = {
    changes: [...firstDownload],
    files: [file(IMG_FILE, "h1"), file(LOGO_FILE, "h2"), file(LOOSE_FILE, "h3")],
    serverTime: at(30),
    calls: [] as { since: string | null; after: string | null }[],
    failAfterCalls: Infinity,
  };
  const page = <T,>(items: T[], after: string | null) => {
    const start = after ? Number(after) : 0;
    const next = start + size < items.length ? String(start + size) : null;
    return { items: items.slice(start, start + size), nextCursor: next };
  };
  const server: CatalogServer = {
    changes: async (since, after) => {
      state.calls.push({ since, after });
      if (state.calls.length > state.failAfterCalls) throw new TypeError("Network request failed");
      const relevant = since ? state.changes.filter((change) => change.changedAt >= since) : state.changes;
      return { ...page(relevant, after), serverTime: state.serverTime };
    },
    fileChanges: async (since, after) => page(state.files.filter((change) => change.changedAt >= since), after),
  };
  return { state, server };
}

let device: TestDevice;

beforeEach(() => {
  device = testDevice();
});

async function open() {
  return localCatalog(await device.files.open(CATALOG), device.images);
}

describe("la primera descarga", () => {
  it("deja el catálogo listo para leer como la API, sin precios ni stock", async () => {
    const { server } = fakeServer();
    const progress: Progress[] = [];
    await syncCatalog(device, server, (step) => progress.push(step));

    const catalog = await open();
    expect(await catalog.partners()).toEqual([
      expect.objectContaining({ partnerId: 5, name: "Aliado Mar", code: "ALI-005", logoUrl: device.images.uri(LOGO_FILE) }),
    ]);
    // Solo los segmentos con productos para mostrar
    expect((await catalog.segments(5)).map((segment) => segment.name)).toEqual(["Atún"]);

    const page = await catalog.products({ partnerId: 5 }, 0, 20);
    expect(page.page).toEqual({ number: 0, size: 20, totalElements: 1, totalPages: 1 });
    expect(page.items[0]).toEqual({
      productId: PRODUCT,
      slug: "atun-en-aceite",
      name: "Atún en aceite",
      brandName: "Marca Ñandú",
      partnerName: "Aliado Mar",
      categoryName: "Enlatados",
      segmentName: "Atún",
      mainUnitsPerBox: 48,
      mainImageUrl: device.images.uri(IMG_FILE),
      mainPresentationId: null,
      presentationCount: 1,
      presentationImages: [],
      soldOut: false,
      isActive: true,
    });

    const product = await catalog.productBySlug("atun-en-aceite");
    expect(product).toMatchObject({
      name: "Atún en aceite",
      brand: { brandId: 50, name: "Marca Ñandú" },
      images: [{ imageId: 900, fileId: IMG_FILE, url: device.images.uri(IMG_FILE) }],
      presentations: [{ reference: "REF-0101", shortName: "ATUN ACEITE 170G", unitsPerBox: 48, availableBoxes: null }],
    });
    expect(JSON.stringify(product)).not.toMatch(/price|stock/i);
    expect(await catalog.productBySlug("sardinas")).toBeNull();

    expect(progress).toContainEqual({ step: "images", done: 2, total: 2 });
    expect(await catalogState(device)).toMatchObject({ status: "ready", updatedAt: expect.any(String), products: 1 });
  });

  it("con varias presentaciones, la tarjeta trae sus miniaturas en orden", async () => {
    const { state, server } = fakeServer();
    const second = "0190a000-0000-7000-8000-0000000000a2";
    const third = "0190a000-0000-7000-8000-0000000000a3";
    const secondImage = "0190a000-0000-7000-8000-0000000000f4";
    state.changes.push(
      up("presentation", second, { presentationId: second, productId: PRODUCT, reference: "REF-0102", shortName: "ATUN 80G", packaging: null, unitsPerBox: 96, sortOrder: 0 }),
      // Sin imagen propia: cuenta, pero no sale miniatura
      up("presentation", third, { presentationId: third, productId: PRODUCT, reference: "REF-0103", shortName: "ATUN 350G", packaging: null, unitsPerBox: 24, sortOrder: 2 }),
      // De menor orden que la general, pero la principal sigue siendo la general, como en la API
      up("product_image", 901, { imageId: 901, productId: PRODUCT, presentationId: second, fileId: secondImage, sortOrder: 0 }),
    );
    state.files.push(file(secondImage, "h4"));
    await syncCatalog(device, server);

    const [item] = (await (await open()).products({}, 0, 20)).items;
    expect(item.mainImageUrl).toBe(device.images.uri(IMG_FILE));
    expect(item.mainPresentationId).toBeNull();
    expect(item.presentationCount).toBe(3);
    expect(item.presentationImages).toEqual([{ presentationId: second, url: device.images.uri(secondImage) }]);
  });

  it("la miniatura no repite la presentación de la imagen principal", async () => {
    const { state, server } = fakeServer();
    const second = "0190a000-0000-7000-8000-0000000000a2";
    const secondImage = "0190a000-0000-7000-8000-0000000000f4";
    const presentationImage = "0190a000-0000-7000-8000-0000000000f5";
    state.changes.push(
      gone("product_image", 900),
      up("presentation", second, { presentationId: second, productId: PRODUCT, reference: "REF-0102", shortName: "ATUN 80G", packaging: null, unitsPerBox: 96, sortOrder: 0 }),
      up("product_image", 902, { imageId: 902, productId: PRODUCT, presentationId: PRES, fileId: presentationImage, sortOrder: 1 }),
      up("product_image", 901, { imageId: 901, productId: PRODUCT, presentationId: second, fileId: secondImage, sortOrder: 2 }),
    );
    state.files.push(file(secondImage, "h4"), file(presentationImage, "h5"));
    await syncCatalog(device, server);

    const [item] = (await (await open()).products({}, 0, 20)).items;
    expect(item.mainImageUrl).toBe(device.images.uri(presentationImage));
    expect(item.mainPresentationId).toBe(PRES);
    expect(item.presentationImages).toEqual([{ presentationId: second, url: device.images.uri(secondImage) }]);
  });

  it("solo baja las imágenes que el catálogo usa", async () => {
    const { server } = fakeServer();
    await syncCatalog(device, server);

    expect(savedImages(device)).toEqual([IMG_FILE, LOGO_FILE]);
  });

  it("busca sin tildes, por referencia, marca o aliado", async () => {
    const { server } = fakeServer();
    await syncCatalog(device, server);
    const catalog = await open();
    const names = async (q: string) => (await catalog.products({ q }, 0, 20)).items.map((item: { name: string }) => item.name);

    expect(await names("atun")).toEqual(["Atún en aceite"]);
    expect(await names("ACEITE at")).toEqual(["Atún en aceite"]);
    expect(await names("ref-0101")).toEqual(["Atún en aceite"]);
    expect(await names("nandu")).toEqual(["Atún en aceite"]);
    expect(await names("aliado mar")).toEqual(["Atún en aceite"]);
    expect(await names('"sardinas')).toEqual([]);
  });
});

describe("actualizar", () => {
  it("con since solo pide lo que cambió y aplica lo editado y lo retirado", async () => {
    const { state, server } = fakeServer();
    await syncCatalog(device, server);
    state.calls.length = 0;
    state.changes.push(
      up("product", PRODUCT, { productId: PRODUCT, brandId: 50, segmentId: 100, slug: "atun-en-aceite", name: "Atún lomitos", description: null }, 40),
      gone("product_image", 900, 40),
    );
    state.files.push({ ...file(IMG_FILE, "h1", "removed"), changedAt: at(40) });
    state.serverTime = at(50);

    await syncCatalog(device, server);

    expect(state.calls[0]).toEqual({ since: at(30), after: null });
    const catalog = await open();
    const page = await catalog.products({}, 0, 20);
    expect(page.items.map((item: { name: string; mainImageUrl?: string | null }) => [item.name, item.mainImageUrl])).toEqual([["Atún lomitos", null]]);
    expect(savedImages(device)).toEqual([LOGO_FILE]);
  });

  it("una imagen reemplazada se baja otra vez; una igual, no", async () => {
    const { state, server } = fakeServer();
    await syncCatalog(device, server);
    device.downloads.length = 0;
    state.files.push({ ...file(IMG_FILE, "h9", "replaced"), changedAt: at(40) });

    await syncCatalog(device, server);

    expect(device.downloads).toEqual([`https://cdn.example.com/${IMG_FILE}/h9.webp`]);
  });

  it("si se desactiva la marca, sus productos dejan de verse", async () => {
    const { state, server } = fakeServer();
    await syncCatalog(device, server);
    state.changes.push(gone("brand", 50, 40));

    await syncCatalog(device, server);

    expect((await (await open()).products({}, 0, 20)).items).toEqual([]);
  });
});

describe("si se corta", () => {
  it("queda el catálogo anterior y al reintentar sigue desde donde quedó", async () => {
    const { state, server } = fakeServer(2);
    await syncCatalog(device, server);
    state.changes.push(
      up("segment", 102, { segmentId: 102, categoryId: 10, name: "Calamar", sortOrder: 3 }, 40),
      up("segment", 103, { segmentId: 103, categoryId: 10, name: "Pulpo", sortOrder: 4 }, 41),
      up("segment", 104, { segmentId: 104, categoryId: 10, name: "Mejillón", sortOrder: 5 }, 42),
    );
    state.serverTime = at(50);
    state.calls.length = 0;
    state.failAfterCalls = 1;

    await expect(syncCatalog(device, server)).rejects.toThrow("Network request failed");
    expect(await catalogState(device)).toMatchObject({ status: "interrupted", updatedAt: expect.any(String) });
    // La copia en uso no cambió
    const before = await device.files.open(CATALOG);
    expect(await before.getAllAsync("select segment_id from segment where segment_id >= 102")).toEqual([]);
    await before.closeAsync();

    state.failAfterCalls = Infinity;
    await syncCatalog(device, server);

    expect(state.calls.map((call) => call.after)).toEqual([null, "2", "2"]);
    expect(state.calls.every((call) => call.since === at(30))).toBe(true);
    const after = await device.files.open(CATALOG);
    expect(await after.getAllAsync("select segment_id from segment where segment_id >= 102 order by 1")).toEqual([
      { segment_id: 102 },
      { segment_id: 103 },
      { segment_id: 104 },
    ]);
    expect(await catalogState(device)).toMatchObject({ status: "ready" });
  });

  it("si fallan imágenes, el catálogo igual queda en uso y al reintentar se piden solo esas", async () => {
    const { server } = fakeServer();
    device.failOn = (url) => url.includes(LOGO_FILE);
    await syncCatalog(device, server);

    expect(await catalogState(device)).toMatchObject({ status: "ready", products: 1, missingImages: 1 });
    const catalog = await open();
    expect((await catalog.partners())[0].logoUrl).toBeNull();
    expect((await catalog.products({}, 0, 20)).items[0].mainImageUrl).toBe(device.images.uri(IMG_FILE));
    await catalog.db.closeAsync();

    device.failOn = undefined;
    device.downloads.length = 0;
    await syncCatalog(device, server);

    expect(device.downloads).toEqual([`https://cdn.example.com/${LOGO_FILE}/h2.webp`]);
    expect(await catalogState(device)).toMatchObject({ status: "ready", missingImages: 0 });
  });
});

it("sin descargar, lo dice", async () => {
  expect(await catalogState(device)).toEqual({ status: "none" });
});
