import { act, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

import { avena, centro, fakeCart, jabon, norte, otraAgencia, registration } from "../test/fakeCart";
import { admin, json, renderAt, serve } from "../test/fakeServer";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

const CATALOG = "/api/v1/catalog";
const otherPresentation = "0190a000-0000-7000-8000-0000000000a2";

type Cart = ReturnType<typeof fakeCart>;

/** El detalle de las galletas y una lista con tres tarjetas; las cajas salen del carrito falso, como en la API. */
function catalogOf(cart: Cart) {
  const left = (id: string, agencyId: string | null) => {
    if (!agencyId) return undefined;
    const held = cart.state.expiresAt > Date.now() ? (cart.state.boxes[id] ?? 0) : 0;
    return (cart.state.stock[id]?.[Number(agencyId)] ?? 0) - held;
  };
  const summary = (slug: string, name: string, mainPresentationId: string | null, presentationCount: number, soldOut = false) => ({
    productId: `0190a000-0000-7000-8000-${slug.length.toString().padStart(12, "0")}`,
    slug, name, brandName: "Marca Kiwi", partnerName: "Aliado Dulcero", categoryName: "Galletería", segmentName: "Dulces",
    mainImageUrl: null, mainPresentationId, mainUnitsPerBox: 12, presentationCount, presentationImages: [], soldOut, isActive: true,
  });
  return (request: Request) => {
    const url = new URL(request.url);
    const agencyId = url.searchParams.get("agencyId");
    if (url.pathname === `${CATALOG}/lines` || url.pathname === `${CATALOG}/partners`) return json(200, { items: [] });
    if (url.pathname === `${CATALOG}/products`) {
      const items = [
        summary("galletas-de-avena", "Galletas de avena", avena, 1, left(avena, agencyId) === 0),
        summary("surtido", "Surtido", null, 4),
        summary("jabon-de-barra", "Jabón de barra", null, 1),
      ];
      return json(200, { items, page: { number: 0, size: 20, totalElements: 3, totalPages: 1 } });
    }
    const presentation = (presentationId: string, shortName: string, unitsPerBox: number, boxes: number | undefined, soldOut = boxes === 0) => ({
      presentationId, reference: shortName, shortName, packaging: null, unitsPerBox, sortOrder: 0, soldOut, isActive: true,
      ...(boxes === undefined ? {} : { availableBoxes: boxes }),
    });
    const product = (slug: string, name: string, presentations: object[]) =>
      json(200, { productId: avena, slug, name, commercialName: name, description: null, brand: { brandId: 70, name: "Marca Kiwi", isActive: true }, segmentId: 1, isActive: true, presentations, images: [] });
    if (url.pathname === `${CATALOG}/product-pages/galletas-de-avena`) {
      return product("galletas-de-avena", "Galletas de avena", [
        presentation(avena, "GALL AVENA X12", 12, left(avena, agencyId)),
        presentation(otherPresentation, "GALL AVENA X24", 24, agencyId ? 0 : undefined, true),
      ]);
    }
    if (url.pathname === `${CATALOG}/product-pages/jabon-de-barra`) {
      return product("jabon-de-barra", "Jabón de barra", [presentation(jabon, "JABON BARRA X50", 50, left(jabon, agencyId))]);
    }
    return undefined;
  };
}

function open(path: string, cart: Cart, session?: Parameters<typeof serve>[1]) {
  const catalog = catalogOf(cart);
  const calls = serve(async (request) => (await cart.handler(request)) ?? catalog(request), session);
  return { router: renderAt(path), calls };
}

const changesIn = (calls: Request[]) => calls.filter((c) => c.url.includes("/carts/me") && c.method !== "GET");
const INVALID_BOXES = "Escribe un número entero de cajas, mayor que cero.";
const PRODUCT = `/producto/galletas-de-avena?presentacion=${avena}`;

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe("Agregar desde el detalle (HU-QUO-001)", () => {
  it("muestra para cuál sucursal es y las cajas de su agencia, agrega y vuelve a sumar", async () => {
    const cart = fakeCart();
    const { calls } = open(PRODUCT, cart);

    expect(await screen.findByText("18 cajas disponibles")).toBeInTheDocument();
    expect(screen.getByText(/Para: Calle 1 # 2-3 · Neiva/)).toBeInTheDocument();
    // Nunca se pide el producto sin la agencia: no parpadea
    const asked = calls.filter((c) => c.url.includes("/product-pages/")).map((c) => new URL(c.url).searchParams.get("agencyId"));
    expect(asked).toEqual(["1"]);

    await userEvent.click(screen.getByRole("button", { name: "Sumar una caja de GALL AVENA X12" }));
    await userEvent.click(screen.getByRole("button", { name: "Agregar 2 cajas" }));

    expect(await screen.findByText(/Agregado al carrito/)).toBeInTheDocument();
    const main = within(screen.getByRole("main"));
    expect(main.getByText(/2 cajas en tu carrito/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Carrito, 2 cajas" })).toHaveAttribute("href", "/carrito");
    expect(await screen.findByText("16 cajas disponibles")).toBeInTheDocument();

    await userEvent.click(screen.getByRole("button", { name: "Agregar 1 caja" }));
    expect(await main.findByText(/3 cajas en tu carrito/)).toBeInTheDocument();
    expect(cart.state.boxes[avena]).toBe(3);
  });

  it("si se lleva todas no dice agotado, y no puede pedir más", async () => {
    open(PRODUCT, fakeCart({ boxes: { [avena]: 18 } }));

    const item = await screen.findByRole("listitem", { name: /GALL AVENA X12/ });
    expect(within(item).queryByText("Agotado")).not.toBeInTheDocument();
    expect(screen.getAllByText("Ya llevas todas las cajas disponibles").length).toBeGreaterThan(0);
    expect(screen.queryByRole("button", { name: /^Agregar/ })).not.toBeInTheDocument();
    expect(within(screen.getByRole("listitem", { name: /GALL AVENA X24/ })).getByText("Agotado")).toBeInTheDocument();
  });

  it("si pide más de lo que hay, dice cuántas hay y lo que tenía queda igual", async () => {
    const cart = fakeCart({ boxes: { [avena]: 2 } });
    open(PRODUCT, cart);

    await screen.findByText("16 cajas disponibles");
    cart.state.stock[avena] = { 1: 3 };
    const boxes = screen.getByRole("spinbutton", { name: "Cajas de GALL AVENA X12" });
    await userEvent.clear(boxes);
    await userEvent.type(boxes, "5");
    await userEvent.click(screen.getByRole("button", { name: "Agregar 5 cajas" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Solo hay 3 cajas disponibles, contando las 2 que ya llevas.");
    expect(cart.state.boxes[avena]).toBe(2);
  });

  it.each(["0", "-1", "1.5", ""])("si escribe «%s» cajas, dice por qué no se puede y no agrega nada (CA4)", async (typed) => {
    const { calls } = open(PRODUCT, fakeCart());
    const boxes = await screen.findByRole("spinbutton", { name: "Cajas de GALL AVENA X12" });
    await userEvent.clear(boxes);
    if (typed) await userEvent.type(boxes, typed);
    await userEvent.click(screen.getByRole("button", { name: "Agregar" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(INVALID_BOXES);
    expect(changesIn(calls)).toHaveLength(0);

    // Al corregirlo, agrega y el error se va
    await userEvent.clear(boxes);
    await userEvent.type(boxes, "2");
    await userEvent.click(screen.getByRole("button", { name: "Agregar 2 cajas" }));
    expect(await screen.findByText(/Agregado al carrito/)).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("si otra pestaña cambió el carrito, lo recarga y suma sobre lo nuevo", async () => {
    const cart = fakeCart({ boxes: { [avena]: 2 } });
    const { calls } = open(PRODUCT, cart);
    await screen.findByText("16 cajas disponibles");
    cart.state.beforeNextChange = () => {
      cart.state.boxes[avena] = 5;
      cart.state.version++;
    };

    await userEvent.click(screen.getByRole("button", { name: "Agregar 1 caja" }));
    expect(await within(screen.getByRole("main")).findByText(/6 cajas en tu carrito/)).toBeInTheDocument();
    expect(changesIn(calls)).toHaveLength(2);
  });

  it("dos toques seguidos suman los dos", async () => {
    const cart = fakeCart();
    open(PRODUCT, cart);
    const add = await screen.findByRole("button", { name: "Agregar 1 caja" });
    act(() => {
      add.click();
      add.click();
    });
    await waitFor(() => expect(cart.state.boxes[avena]).toBe(2));
  });

  it("sin sesión invita a ingresar, y agregar lleva allá", async () => {
    const { router } = open(PRODUCT, fakeCart(), { signedIn: false });
    expect(await screen.findByRole("link", { name: "Ingresa para ver cuántas cajas hay" })).toHaveAttribute("href", "/ingresar");
    expect(screen.queryByRole("link", { name: /^Carrito/ })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Agregar 1 caja" }));
    expect(router.state.location.pathname).toBe("/ingresar");
  });

  it("el personal interno no ve el botón ni el carrito", async () => {
    const { calls } = open(PRODUCT, fakeCart(), { me: admin });
    expect(await screen.findByRole("listitem", { name: /GALL AVENA X12/ })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^Agregar/ })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /^Carrito/ })).not.toBeInTheDocument();
    expect(calls.some((c) => c.url.includes("/carts/me"))).toBe(false);
  });

  it("si la agencia ya no lo atiende, el catálogo se ve igual, sin el número de cajas", async () => {
    const cart = fakeCart();
    const catalog = catalogOf(cart);
    serve(async (request) => {
      if (request.url.includes("agencyId=")) return json(403, { status: 403, code: "agency_not_allowed", title: "Esa agencia no te atiende" });
      return (await cart.handler(request)) ?? catalog(request);
    });
    renderAt(PRODUCT);
    expect(await screen.findByRole("heading", { level: 1, name: "Galletas de avena" })).toBeInTheDocument();
    expect(screen.queryByText(/cajas disponibles/)).not.toBeInTheDocument();
  });
});

describe("Quién no puede agregar", () => {
  it.each([
    ["sin negocio registrado", null, "Registra tu negocio para poder pedir"],
    ["con el registro en revisión", registration("pending"), "Estamos revisando tu negocio"],
    ["con el registro en cartera", registration("new_customer"), "Estamos revisando tu negocio"],
    ["con el registro rechazado", registration("rejected"), "Revisa los datos de tu negocio"],
    ["con el registro retirado", registration("revoked"), "Revisa los datos de tu negocio"],
    ["sin sucursales habilitadas", registration("approved", [{ ...registration().branches[0], canReserve: false, disabled: true }]), "No tienes sucursales habilitadas"],
    ["con las reservas suspendidas", registration("approved", [{ ...registration().branches[0], canReserve: false }]), "Tu cuenta no puede apartar cajas por ahora"],
  ])("%s, le dice por qué", async (_, mine, title) => {
    const { calls } = open(PRODUCT, fakeCart({ branches: [], registration: mine }));
    await userEvent.click(await screen.findByRole("button", { name: "Agregar 1 caja" }));
    expect(await screen.findByRole("dialog", { name: title })).toBeInTheDocument();
    expect(changesIn(calls)).toHaveLength(0);
  });

  it("en revisión puede pedir la verificación rápida desde ahí", async () => {
    const cart = fakeCart({ branches: [], registration: registration("pending") });
    const catalog = catalogOf(cart);
    const calls = serve(async (request) => {
      if (request.url.endsWith("/quick-review")) {
        cart.state.registration = { ...registration("pending"), quickReviewRequested: true };
        return json(204, null);
      }
      return (await cart.handler(request)) ?? catalog(request);
    });
    renderAt(PRODUCT);
    await userEvent.click(await screen.findByRole("button", { name: "Agregar 1 caja" }));
    const dialog = within(await screen.findByRole("dialog"));
    await userEvent.click(dialog.getByRole("button", { name: "Pedir verificación rápida" }));
    expect(await dialog.findByText(/Pediste la verificación rápida/)).toBeInTheDocument();
    expect(calls.some((c) => c.url.endsWith("/quick-review"))).toBe(true);
  });
});

describe("Escoger la sucursal", () => {
  it("con varias, la pregunta la primera vez y sigue agregando", async () => {
    const cart = fakeCart({ branches: [centro, norte, { ...otraAgencia, canReserve: false }] });
    open(PRODUCT, cart);

    expect(await screen.findByRole("button", { name: "Escoge tu sucursal para ver cuántas cajas hay" })).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Agregar 1 caja" }));
    const dialog = within(await screen.findByRole("dialog", { name: "¿Para cuál sucursal es?" }));
    expect(dialog.getAllByRole("radio")).toHaveLength(2);
    await userEvent.click(dialog.getByRole("radio", { name: /Carrera 5 # 6-7/ }));
    await userEvent.click(dialog.getByRole("button", { name: "Usar esta sucursal" }));

    expect(await within(screen.getByRole("main")).findByText(/1 caja en tu carrito/)).toBeInTheDocument();
    expect(screen.getByText(/Para: Carrera 5 # 6-7 · Neiva/)).toBeInTheDocument();
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("al cambiar a otra agencia avisa antes y después dice qué se ajustó", async () => {
    const cart = fakeCart({ branches: [centro, otraAgencia], branch: centro, boxes: { [avena]: 4, [jabon]: 1 } });
    open("/carrito", cart);

    await userEvent.click(await screen.findByRole("button", { name: "Cambiar de sucursal" }));
    const dialog = within(await screen.findByRole("dialog"));
    expect(dialog.getByRole("radio", { name: /Calle 1 # 2-3/ })).toBeChecked();
    expect(dialog.queryByText(/la atiende otra agencia/)).not.toBeInTheDocument();
    await userEvent.click(dialog.getByRole("radio", { name: /Avenida 8 # 9-10/ }));
    expect(dialog.getByText("Esta sucursal la atiende otra agencia. Vamos a revisar cuántas cajas hay allá.")).toBeInTheDocument();
    await userEvent.click(dialog.getByRole("button", { name: "Usar esta sucursal" }));

    expect(await screen.findByText("De Galletas de avena hay 1 caja disponible. Ajustamos tu carrito a 1.")).toBeInTheDocument();
    expect(screen.getByText("De Jabón de barra no hay cajas disponibles. Sigue en tu carrito, sin cajas apartadas.")).toBeInTheDocument();
    expect(within(screen.getByRole("listitem", { name: /Jabón de barra/ })).getByText("Sin cajas disponibles")).toBeInTheDocument();
    expect(screen.getByText("1 caja · 1 producto")).toBeInTheDocument();
  });

  it("con una sola sucursal no hay nada que cambiar", async () => {
    open("/carrito", fakeCart({ boxes: { [avena]: 1 } }));
    expect(await screen.findByText(/Para: Calle 1 # 2-3 · Neiva/)).toBeInTheDocument();
    await screen.findByRole("listitem", { name: /Galletas de avena/ });
    expect(screen.queryByRole("button", { name: "Cambiar de sucursal" })).not.toBeInTheDocument();
  });
});

describe("La tarjeta del catálogo", () => {
  it("con una presentación agrega una caja; con varias lleva al detalle", async () => {
    const cart = fakeCart();
    const { calls } = open("/buscar?q=algo", cart);

    const list = within(await screen.findByRole("list", { name: "Productos" }));
    expect(list.getByRole("link", { name: "Escoger presentación de Surtido" })).toHaveAttribute("href", "/producto/surtido");
    expect(list.queryByRole("button", { name: /Surtido/ })).not.toBeInTheDocument();
    await userEvent.click(list.getByRole("button", { name: "+ caja de Galletas de avena" }));
    expect(await list.findByText("1 caja en tu carrito")).toBeInTheDocument();
    expect(new URL(calls.find((c) => c.url.includes("/products?"))!.url).searchParams.get("agencyId")).toBe("1");

    // La tarjeta no trae cuál es su única presentación si la imagen es del producto: la busca en el detalle
    await userEvent.click(list.getByRole("button", { name: "+ caja de Jabón de barra" }));
    await waitFor(() => expect(cart.state.boxes[jabon]).toBe(1));
  });

  it("el personal interno no ve los botones", async () => {
    open("/buscar?q=algo", fakeCart(), { me: admin });
    const list = within(await screen.findByRole("list", { name: "Productos" }));
    expect(list.queryByRole("button")).not.toBeInTheDocument();
    expect(list.queryByRole("link", { name: /Escoger presentación/ })).not.toBeInTheDocument();
  });
});

describe("El carrito (/carrito)", () => {
  const two = { [avena]: 2, [jabon]: 1 };

  it("sin sesión lleva a ingresar", async () => {
    const { router } = open("/carrito", fakeCart(), { signedIn: false });
    await waitFor(() => expect(router.state.location.pathname).toBe("/ingresar"));
  });

  it("vacío, invita al catálogo", async () => {
    open("/carrito", fakeCart());
    expect(await screen.findByText(/Tu carrito está vacío/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Explora el catálogo" })).toHaveAttribute("href", "/catalogo");
  });

  it("muestra los productos, el total y el tiempo con la hora del servidor, aunque el reloj esté corrido", async () => {
    open("/carrito", fakeCart({ boxes: two, secondsLeft: 272, skew: -3 * 3600_000 }));
    expect(await screen.findByRole("timer")).toHaveTextContent(/Tus cajas están reservadas por 4:3[12]/);
    expect(screen.getByText("3 cajas · 2 productos")).toBeInTheDocument();
    expect(within(screen.getByRole("listitem", { name: /Jabón de barra/ })).getByText(/Caja × 50/)).toBeInTheDocument();
  });

  it("varios toques seguidos mandan un solo cambio y renuevan la reserva", async () => {
    const cart = fakeCart({ boxes: two, secondsLeft: 100 });
    const { calls } = open("/carrito", cart);
    const plus = await screen.findByRole("button", { name: "Sumar una caja de Galletas de avena" });
    await userEvent.click(plus);
    await userEvent.click(plus);
    expect(screen.getByRole("spinbutton", { name: "Cajas de Galletas de avena" })).toHaveValue(4);
    await waitFor(() => expect(cart.state.boxes[avena]).toBe(4));
    expect(await screen.findByText("5 cajas · 2 productos")).toBeInTheDocument();
    expect(changesIn(calls)).toHaveLength(1);
    expect(screen.getByRole("timer")).toHaveTextContent(/(5:00|4:5\d)/);
  });

  it("si no alcanza, lo dice y vuelve a lo que tenía", async () => {
    const cart = fakeCart({ boxes: { [jabon]: 5 } });
    open("/carrito", cart);
    await userEvent.click(await screen.findByRole("button", { name: "Sumar una caja de Jabón de barra" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Ya llevas todas las cajas disponibles.");
    expect(screen.getByRole("spinbutton", { name: "Cajas de Jabón de barra" })).toHaveValue(5);
  });

  it("escribir más del tope lo dice con las palabras del servidor", async () => {
    open("/carrito", fakeCart({ boxes: { [avena]: 2 } }));
    const boxes = await screen.findByRole("spinbutton", { name: "Cajas de Galletas de avena" });
    await userEvent.clear(boxes);
    await userEvent.type(boxes, "51{Enter}");
    expect(await screen.findByRole("alert")).toHaveTextContent(/hasta 50 cajas/);
    expect(boxes).toHaveValue(2);
  });

  it.each(["0", "-1", "1.5", ""])("escribir «%s» cajas no cambia nada y dice por qué (CA4)", async (typed) => {
    const { calls } = open("/carrito", fakeCart({ boxes: { [avena]: 2 } }));
    const boxes = await screen.findByRole("spinbutton", { name: "Cajas de Galletas de avena" });
    await userEvent.clear(boxes);
    if (typed) await userEvent.type(boxes, typed);
    await userEvent.tab();
    expect(await screen.findByRole("alert")).toHaveTextContent(INVALID_BOXES);
    expect(boxes).toHaveValue(2);
    expect(changesIn(calls)).toHaveLength(0);
  });

  it("al quitar, el foco pasa al siguiente y después al título", async () => {
    open("/carrito", fakeCart({ boxes: two }));
    await userEvent.click(await screen.findByRole("button", { name: "Quitar Galletas de avena" }));
    await waitFor(() => expect(screen.getByRole("button", { name: "Quitar Jabón de barra" })).toHaveFocus());
    await userEvent.click(screen.getByRole("button", { name: "Quitar Jabón de barra" }));
    await waitFor(() => expect(screen.getByRole("heading", { level: 1, name: "Carrito" })).toHaveFocus());
    expect(screen.getByText(/Tu carrito está vacío/)).toBeInTheDocument();
  });

  it("vaciar pide confirmar", async () => {
    const cart = fakeCart({ boxes: two });
    open("/carrito", cart);
    await userEvent.click(await screen.findByRole("button", { name: "Vaciar carrito" }));
    await userEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Cancelar" }));
    expect(cart.state.boxes).toEqual(two);
    await userEvent.click(screen.getByRole("button", { name: "Vaciar carrito" }));
    await userEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Sí, vaciar" }));
    expect(await screen.findByText(/Tu carrito está vacío/)).toBeInTheDocument();
  });

  it("avisa en el último minuto, y al vencer deja volver a reservar", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    const cart = fakeCart({ boxes: { [avena]: 2 }, secondsLeft: 65 });
    open("/carrito", cart);
    expect(await screen.findByRole("timer")).toHaveTextContent(/reservadas por 1:0\d/);

    await act(() => vi.advanceTimersByTimeAsync(20_000));
    expect(screen.getByRole("timer")).toHaveTextContent(/La reserva vence en 0:4\d. Cualquier cambio la renueva/);
    expect(screen.getByText("Queda menos de 1 minuto de la reserva.")).toBeInTheDocument();

    cart.state.stock[avena] = { 1: 1 };
    await act(() => vi.advanceTimersByTimeAsync(50_000));
    expect(screen.queryByRole("timer")).not.toBeInTheDocument();
    expect(screen.getAllByText(/Pasaron 5 minutos sin cambios y liberamos las cajas/).length).toBeGreaterThan(0);
    expect(screen.getByRole("listitem", { name: /Galletas de avena/ })).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Volver a reservar" }));
    expect(await screen.findByText("De Galletas de avena hay 1 caja disponible. Ajustamos tu carrito a 1.")).toBeInTheDocument();
    expect(screen.getByRole("timer")).toBeInTheDocument();
  });

  it("al volver a reservar lo anuncia, y el foco queda en el título porque el botón desaparece", async () => {
    open("/carrito", fakeCart({ boxes: two, secondsLeft: 0 }));
    await userEvent.click(await screen.findByRole("button", { name: "Volver a reservar" }));
    expect(await screen.findByText("Volvimos a apartar tus cajas.")).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 1, name: "Carrito" })).toHaveFocus();
  });

  it("si vence sin conexión, igual dice que se liberaron", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const cart = fakeCart({ boxes: { [avena]: 2 }, secondsLeft: 5 });
    let online = true;
    serve((request) => {
      if (!online) throw new TypeError("Failed to fetch");
      return cart.handler(request);
    });
    renderAt("/carrito");
    expect(await screen.findByRole("timer")).toBeInTheDocument();
    online = false;
    await act(() => vi.advanceTimersByTimeAsync(8_000));
    expect(screen.queryByRole("timer")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Volver a reservar" })).toBeInTheDocument();
  });

  it("si deshabilitan la sucursal lo dice, y todavía puede quitar", async () => {
    const cerrada = { ...centro, canReserve: false };
    const cart = fakeCart({ branches: [cerrada], branch: cerrada, boxes: { [avena]: 2 }, secondsLeft: 0 });
    open("/carrito", cart);
    expect(await screen.findByText(/Esta sucursal no puede pedir por ahora/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Volver a reservar" })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Quitar Galletas de avena" }));
    await waitFor(() => expect(cart.state.boxes).toEqual({}));
  });
});
