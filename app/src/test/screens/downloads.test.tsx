import { fireEvent, screen, waitFor } from "@testing-library/react-native";

import { setNetwork } from "../network";
import { sharedDevice } from "../offlineDevice";
import { json, pathOf, renderApp, serve } from "../fakeServer";

// Descargas (HU-CAT-005, 12-ux-ui/navigation-map.md#app-de-campo): bajar el catálogo, ver en qué va, seguir si se
// cortó y no intentarlo sin internet. Ya descargado, el catálogo se lee de la copia aunque la API no responda.

const PRODUCT = "0190a000-0000-7000-8000-000000000001";
const IMG = "0190a000-0000-7000-8000-0000000000f1";

const change = (entity: string, id: string | number, data: Record<string, unknown>) => ({
  entity,
  id: String(id),
  action: "upsert",
  data,
  changedAt: "2026-12-04T10:00:00Z",
});

const changes = {
  items: [
    change("line", 1, { lineId: 1, code: "food", name: "Comida", sortOrder: 1 }),
    change("category", 10, { categoryId: 10, lineId: 1, name: "Enlatados", sortOrder: 1 }),
    change("segment", 100, { segmentId: 100, categoryId: 10, name: "Atún", sortOrder: 1 }),
    change("partner", 5, { partnerId: 5, lineId: 1, code: null, name: "Aliado Mar", logoFileId: null, sortOrder: 1 }),
    change("brand", 50, { brandId: 50, partnerId: 5, name: "Marca Ñandú" }),
    change("product", PRODUCT, { productId: PRODUCT, brandId: 50, segmentId: 100, slug: "atun", name: "Atún en aceite", description: null }),
    change("presentation", "p1", {
      presentationId: "p1",
      productId: PRODUCT,
      reference: "REF-1",
      shortName: "ATUN 170G",
      packaging: null,
      unitsPerBox: 48,
      sortOrder: 1,
    }),
    change("product_image", 9, { imageId: 9, productId: PRODUCT, presentationId: null, fileId: IMG, sortOrder: 1 }),
  ],
  serverTime: "2026-12-04T09:58:00Z",
  nextCursor: null,
};

const files = {
  items: [
    {
      fileId: IMG,
      action: "created",
      versionNumber: 1,
      contentHash: "h1",
      publicUrl: "https://cdn.example.com/atun.webp",
      changedAt: "2026-12-04T10:00:00Z",
    },
  ],
  nextCursor: null,
};

/** La API con el catálogo para bajar; {@code failChanges} la hace fallar mientras sea true. */
function catalogApi(options: { failChanges?: () => boolean } = {}) {
  return (request: Request) => {
    const path = pathOf(request);
    if (path.endsWith("/catalog/offline/changes")) {
      return options.failChanges?.() ? json(503, { code: "unavailable", status: 503, title: "No disponible" }) : json(200, changes);
    }
    if (path.endsWith("/files/changes")) return json(200, files);
    return undefined;
  };
}

it("sin descargar, invita a descargar; al terminar, el catálogo se lee de la copia", async () => {
  const calls = await serve(catalogApi());
  await renderApp("/downloads");

  expect(await screen.findByText("Descarga el catálogo para verlo sin internet. Mejor con Wi-Fi.")).toBeTruthy();
  await fireEvent.press(screen.getByRole("button", { name: "Descargar catálogo" }));

  expect(await screen.findByText(/^Catálogo del \d+ \w+/)).toBeTruthy();
  expect(screen.getByText(/^1 producto ·/)).toBeTruthy();
  expect(screen.getByRole("button", { name: "Actualizar" })).toBeTruthy();
  const offline = calls.find((call) => pathOf(call).endsWith("/offline/changes"));
  expect(new URL(offline!.url).searchParams.get("since")).toBeNull();
  const images = calls.find((call) => pathOf(call).endsWith("/files/changes"));
  expect(new URL(images!.url).searchParams.get("category")).toBe("catalog_image");

  // La API del catálogo no está en el servidor falso: igual se ve, desde la copia
  await renderApp("/catalog/partner/5?name=Aliado%20Mar");
  expect(await screen.findByText("Atún en aceite")).toBeTruthy();
  expect(calls.some((call) => pathOf(call).endsWith("/catalog/products"))).toBe(false);
});

it("si se corta, lo dice y al reintentar sigue", async () => {
  let failing = true;
  await serve(catalogApi({ failChanges: () => failing }));
  await renderApp("/downloads");

  await fireEvent.press(await screen.findByRole("button", { name: "Descargar catálogo" }));
  expect(await screen.findByText("La descarga se interrumpió.")).toBeTruthy();

  failing = false;
  await fireEvent.press(screen.getByRole("button", { name: "Reintentar" }));
  expect(await screen.findByText(/^Catálogo del/)).toBeTruthy();
});

it("sin internet, el botón se deshabilita con la razón", async () => {
  await serve(catalogApi());
  await renderApp("/downloads");
  await screen.findByRole("button", { name: "Descargar catálogo" });

  setNetwork(false);

  expect(await screen.findByText("Para descargar el catálogo necesitas internet.")).toBeTruthy();
  await waitFor(() => expect(screen.getByRole("button", { name: "Descargar catálogo" })).toBeDisabled());
});

it("si el dispositivo no deja leer lo guardado, lo dice en vez de quedarse cargando", async () => {
  jest.spyOn(console, "warn").mockImplementation(() => undefined);
  const device = sharedDevice();
  const exists = device.files.exists;
  device.files.exists = () => {
    throw new Error("URI is not absolute");
  };
  await serve(catalogApi());
  await renderApp("/downloads");

  expect(await screen.findByText(/No pudimos leer el catálogo guardado/)).toBeTruthy();

  device.files.exists = exists;
  await fireEvent.press(screen.getByRole("button", { name: "Reintentar" }));
  expect(await screen.findByRole("button", { name: "Descargar catálogo" })).toBeTruthy();
});

it("si fallan imágenes, el catálogo queda y dice cuántas faltan", async () => {
  await serve(catalogApi());
  const device = sharedDevice();
  device.failOn = () => true;
  await renderApp("/downloads");

  await fireEvent.press(await screen.findByRole("button", { name: "Descargar catálogo" }));

  expect(await screen.findByText(/^Catálogo del/)).toBeTruthy();
  expect(screen.getByText("Falta 1 imagen.")).toBeTruthy();

  device.failOn = undefined;
  await fireEvent.press(screen.getByRole("button", { name: "Reintentar" }));
  await waitFor(() => expect(screen.queryByText("Falta 1 imagen.")).toBeNull());
  expect(screen.getByRole("button", { name: "Actualizar" })).toBeTruthy();
});
