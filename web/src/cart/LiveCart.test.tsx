import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { live } from "../notifications/liveTopics";
import { avena, centro, fakeCart, jabon, otraAgencia } from "../test/fakeCart";
import { fakeLive } from "../test/fakeLive";
import { admin, json, renderAt, serve } from "../test/fakeServer";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "online" }));

// Lo que cambia sin recargar (12-ux-ui/cart.md#en-vivo)
const other = "0190a000-0000-7000-8000-0000000000a2";
const CART = "/user/queue/cart";
const stockOf = (agencyId: number, presentationId: string) => `/topic/catalog/agencies/${agencyId}/presentations/${presentationId}/stock`;
const GETS_PRODUCT = "/product-pages/galletas-de-avena";

type Cart = ReturnType<typeof fakeCart>;
let realtime: ReturnType<typeof fakeLive>;

beforeEach(() => {
  realtime = fakeLive();
});
afterEach(() => {
  live.reset();
  vi.unstubAllGlobals();
});

/** El detalle de las galletas, con dos presentaciones y las cajas de la agencia que pregunten. */
function product(cart: Cart, request: Request) {
  const url = new URL(request.url);
  if (/\/catalog\/(lines|partners)$/.test(url.pathname)) return json(200, { items: [] });
  if (!url.pathname.endsWith(GETS_PRODUCT)) return undefined;
  const agencyId = url.searchParams.get("agencyId");
  const presentation = (presentationId: string, shortName: string, boxes: number) => ({
    presentationId, reference: shortName, shortName, packaging: null, unitsPerBox: 12, sortOrder: 0, isActive: true,
    soldOut: boxes === 0, ...(agencyId ? { availableBoxes: boxes } : {}),
  });
  return json(200, {
    productId: avena, slug: "galletas-de-avena", name: "Galletas de avena", commercialName: null, description: null, isActive: true,
    brand: { brandId: 70, name: "Marca Kiwi", isActive: true }, segmentId: 1, images: [],
    presentations: [
      presentation(avena, "GALL AVENA X12", agencyId ? (cart.state.stock[avena]?.[Number(agencyId)] ?? 0) : 5),
      presentation(other, "GALL AVENA X24", 2),
    ],
  });
}

function open(path: string, cart: Cart, session?: Parameters<typeof serve>[1]) {
  const calls = serve(async (request) => (await cart.handler(request)) ?? product(cart, request), session);
  renderAt(path);
  return (end: string) => calls.filter((c) => c.method === "GET" && new URL(c.url).pathname.endsWith(end)).length;
}

describe("Las cajas en el detalle", () => {
  it("cambian solas, sin volver a pedir el producto, y lo que estaba escribiendo se queda", async () => {
    realtime.connect();
    const asked = open("/producto/galletas-de-avena?presentacion=" + encodeURIComponent("GALL AVENA X12"), fakeCart());
    const row = await screen.findByRole("listitem", { name: "GALL AVENA X12" });
    expect(row).toHaveTextContent("18 cajas disponibles");
    const boxes = screen.getByRole("spinbutton", { name: /Cajas/ });
    await userEvent.clear(boxes);
    await userEvent.type(boxes, "4");
    const before = asked(GETS_PRODUCT);

    realtime.send(stockOf(1, avena), "stock_changed", { agencyId: 1, presentationId: avena, availableBoxes: 7 });
    // La referencia va justo antes del número
    await waitFor(() => expect(row).toHaveTextContent("X127 cajas disponibles"));
    expect(screen.getByRole("spinbutton", { name: /Cajas/ })).toHaveValue(4);
    expect(screen.getByRole("listitem", { name: "GALL AVENA X24" })).toHaveTextContent("2 cajas disponibles");

    realtime.send(stockOf(1, avena), "stock_changed", { agencyId: 1, presentationId: avena, availableBoxes: 0 });
    await waitFor(() => expect(row).toHaveTextContent("Agotado"));
    expect(screen.queryByRole("button", { name: /Agregar/ })).not.toBeInTheDocument();

    realtime.send(stockOf(1, avena), "stock_changed", { agencyId: 1, presentationId: avena, availableBoxes: 1 });
    await waitFor(() => expect(row).toHaveTextContent("1 caja disponible"));
    expect(screen.getByRole("button", { name: "Agregar 4 cajas" })).toBeInTheDocument();
    expect(asked(GETS_PRODUCT)).toBe(before);
  });

  it("al agregar, con la conexión abierta, el número llega solo; sin ella, lo vuelve a pedir", async () => {
    realtime.connect();
    const asked = open("/producto/galletas-de-avena?presentacion=" + encodeURIComponent("GALL AVENA X12"), fakeCart());
    await screen.findByRole("listitem", { name: "GALL AVENA X12" });
    const before = asked(GETS_PRODUCT);
    await userEvent.click(await screen.findByRole("button", { name: "Agregar 1 caja" }));
    await screen.findByText("Agregado al carrito.");
    expect(asked(GETS_PRODUCT)).toBe(before);

    realtime.drop();
    await userEvent.click(screen.getByRole("button", { name: "Agregar 1 caja" }));
    await waitFor(() => expect(asked(GETS_PRODUCT)).toBe(before + 1));
  });

  it("escucha cada presentación en la agencia de su sucursal, y lo suelta al salir", async () => {
    realtime.connect();
    open("/producto/galletas-de-avena", fakeCart({ branches: [centro, otraAgencia], branch: otraAgencia }));
    await screen.findByRole("listitem", { name: "GALL AVENA X12" });
    expect(realtime.destinations().sort()).toEqual([CART, stockOf(2, avena), stockOf(2, other)].sort());

    await userEvent.click(screen.getAllByRole("link", { name: "Contacto" })[0]!);
    await waitFor(() => expect(realtime.destinations()).toEqual([CART]));
  });

  it("sin sesión, sin sucursal o siendo del personal, no escucha cajas", async () => {
    realtime.connect();
    open("/producto/galletas-de-avena", fakeCart({ branches: [centro, otraAgencia], branch: null }));
    await screen.findByRole("listitem", { name: "GALL AVENA X12" });
    expect(realtime.destinations()).toEqual([CART]);
  });

  it("el personal no escucha ni el carrito", async () => {
    realtime.connect();
    open("/producto/galletas-de-avena", fakeCart(), { me: admin });
    await screen.findByRole("listitem", { name: "GALL AVENA X12" });
    expect(realtime.destinations()).toEqual([]);
  });
});

describe("El carrito en dos pestañas", () => {
  it("si cambia en la otra, esta lo vuelve a pedir", async () => {
    realtime.connect();
    const cart = fakeCart({ boxes: { [avena]: 2 } });
    open("/carrito", cart);
    const row = await screen.findByRole("listitem", { name: /Galletas de avena/ });
    cart.state.boxes[avena] = 6;
    cart.state.version = 3;

    realtime.send(CART, "cart_changed", { version: 3 });

    await waitFor(() => expect(row.querySelector("input")).toHaveValue(6));
  });

  it("la que hizo el cambio ya lo tiene: no lo vuelve a pedir", async () => {
    realtime.connect();
    const cart = fakeCart({ boxes: { [avena]: 2, [jabon]: 1 } });
    const asked = open("/carrito", cart);
    await userEvent.click(await screen.findByRole("button", { name: "Quitar Jabón de barra" }));
    await screen.findByText("Quitamos Jabón de barra.");
    const before = asked("/carts/me");

    realtime.send(CART, "cart_changed", { version: cart.state.version });

    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(asked("/carts/me")).toBe(before);
  });

  it("si el aviso llega antes que la respuesta del cambio, tampoco", async () => {
    realtime.connect();
    const cart = fakeCart({ boxes: { [avena]: 2, [jabon]: 1 } });
    const asked = open("/carrito", cart);
    const button = await screen.findByRole("button", { name: "Quitar Jabón de barra" });
    const before = asked("/carts/me");
    cart.state.beforeNextChange = () => realtime.send(CART, "cart_changed", { version: 1 });
    await userEvent.click(button);
    await screen.findByText("Quitamos Jabón de barra.");
    expect(cart.state.version).toBe(1);
    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(asked("/carts/me")).toBe(before);
  });

  it("al reconectarse vuelve a pedir el carrito, porque pudo perderse un aviso", async () => {
    realtime.connect();
    const cart = fakeCart({ boxes: { [avena]: 2 } });
    open("/carrito", cart);
    const row = await screen.findByRole("listitem", { name: /Galletas de avena/ });
    realtime.drop();
    cart.state.boxes[avena] = 5;
    cart.state.version = 1;
    realtime.connect();
    await waitFor(() => expect(row.querySelector("input")).toHaveValue(5));
  });

  it("al reconectarse también vuelve a pedir el producto que está viendo", async () => {
    realtime.connect();
    const cart = fakeCart();
    open("/producto/galletas-de-avena", cart);
    const row = await screen.findByRole("listitem", { name: "GALL AVENA X12" });
    realtime.drop();
    cart.state.stock[avena] = { 1: 9 };
    realtime.connect();
    await waitFor(() => expect(row).toHaveTextContent("9 cajas disponibles"));
  });
});

describe("Un producto del carrito sin cajas", () => {
  it("si vuelve a haber, lo dice y deja volver a reservar", async () => {
    realtime.connect();
    const cart = fakeCart({ boxes: { [avena]: 2, [jabon]: 1 }, stock: { [avena]: { 1: 5 }, [jabon]: { 1: 0 } } });
    open("/carrito", cart);
    expect(await screen.findByText("Sin cajas disponibles")).toBeInTheDocument();
    // Lo apartado no se escucha: nadie se lo puede quitar
    expect(realtime.destinations().sort()).toEqual([CART, stockOf(1, jabon)].sort());

    cart.state.stock[jabon] = { 1: 3 };
    cart.state.returned = [jabon];
    realtime.send(stockOf(1, jabon), "stock_changed", { agencyId: 1, presentationId: jabon, availableBoxes: 3 });

    expect(await screen.findByText("Volvió a haber cajas de un producto que no tenías apartado.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Volver a reservar" })).toBeInTheDocument();
  });

  it("si sigue sin haber, no pide nada", async () => {
    realtime.connect();
    const cart = fakeCart({ boxes: { [jabon]: 1 }, stock: { [jabon]: { 1: 0 } } });
    const asked = open("/carrito", cart);
    await screen.findByText("Sin cajas disponibles");
    const before = asked("/carts/me");
    realtime.send(stockOf(1, jabon), "stock_changed", { agencyId: 1, presentationId: jabon, availableBoxes: 0 });
    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(asked("/carts/me")).toBe(before);
  });

  it("si la reserva venció y otro se llevó las cajas, pasa a sin cajas", async () => {
    realtime.connect();
    const cart = fakeCart({ boxes: { [avena]: 2 }, secondsLeft: 0 });
    open("/carrito", cart);
    await screen.findByRole("button", { name: "Volver a reservar" });
    cart.state.stock[avena] = { 1: 0 };
    realtime.send(stockOf(1, avena), "stock_changed", { agencyId: 1, presentationId: avena, availableBoxes: 0 });
    expect(await screen.findByText("Sin cajas disponibles")).toBeInTheDocument();
  });
});
