import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { live } from "../notifications/liveTopics";
import { fakeCart, orderOf, quoteOf } from "../test/fakeCart";
import { fakeLive } from "../test/fakeLive";
import { renderAt, serve } from "../test/fakeServer";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "online" }));

// Confirmar como pedido, el recibo y pagar por transferencia (12-ux-ui/quote-confirm.md, C1 a C3)

const priced = (overrides = {}) =>
  quoteOf(45, {
    status: "priced",
    advisorName: "Laura",
    takenAt: "2026-12-16T13:25:00Z",
    pricedAt: "2026-12-16T13:32:00Z",
    subtotalAmount: "128000.00",
    taxAmount: "24320.00",
    totalAmount: "152320.00",
    taxRate: "19.00",
    items: [
      { quoteItemId: 450, presentationId: "0190a000-0000-7000-8000-0000000000a1", reference: "REF-0001", description: "Galletas de avena", unitsPerBox: 12, boxes: 2, pricePerBox: "45000.00", lineTotal: "90000.00" },
      { quoteItemId: 451, presentationId: "0190a000-0000-7000-8000-0000000000a3", reference: "REF-0003", description: "Jabón de barra", unitsPerBox: 50, boxes: 1, pricePerBox: "38000.00", lineTotal: "38000.00" },
    ],
    ...overrides,
  });
const QUOTE = `/cotizaciones/${quoteOf(45).quoteId}`;
const ORDER = `/pedidos/${orderOf(priced()).orderId}`;
let realtime: ReturnType<typeof fakeLive>;

beforeEach(() => {
  realtime = fakeLive();
  realtime.connect();
});
afterEach(() => {
  live.reset();
  vi.unstubAllGlobals();
});

function open(path: string, cart: ReturnType<typeof fakeCart>) {
  serve((request) => cart.handler(request));
  return renderAt(path);
}

/** La ventana de la pasarela: se abre en blanco al hacer clic y después va a la página de pago. */
function paymentWindow() {
  const popup = { location: { href: "" }, closed: false, close: vi.fn() };
  const opener = vi.fn(() => popup);
  vi.stubGlobal("open", opener);
  return { popup, opener };
}

async function startConfirming() {
  await userEvent.click(await screen.findByRole("button", { name: "Confirmar como pedido" }));
  return screen.getByRole("form", { name: `Confirmar ${quoteOf(45).quoteNumber}` });
}

describe("Confirmar (C1)", () => {
  it("contra entrega a la sucursal crea el pedido y lleva al recibo", async () => {
    const cart = fakeCart({ quotes: [priced()] });
    const router = open(QUOTE, cart);

    const form = await startConfirming();
    expect(form).toHaveTextContent("Total $ 152.320");
    await userEvent.click(within(form).getByRole("radio", { name: "Contra entrega: pagas cuando recibes" }));
    await userEvent.click(within(form).getByRole("radio", { name: "Calle 1 # 2-3 · Neiva (tu sucursal)" }));
    await userEvent.click(within(form).getByRole("button", { name: "Confirmar pedido" }));

    const title = await screen.findByRole("heading", { name: "Pedido PED-2026-000045 confirmado" });
    expect(title).toHaveFocus();
    expect(router.state.location.pathname).toBe(ORDER);
    expect(cart.state.confirmed).toEqual([{ paymentMethod: "cash_on_delivery", deliveryType: "registered_address" }]);
    const receipt = screen.getByRole("region", { name: "Tu pedido" });
    expect(receipt).toHaveTextContent("Total$ 152.320");
    expect(receipt).toHaveTextContent("PagoContra entrega");
    expect(receipt).toHaveTextContent("EntregaCalle 1 # 2-3 · Neiva");
    expect(receipt).toHaveTextContent("Te atiendeLaura");
    expect(screen.getByText("Laura alista tu pedido y te avisa cuando salga.")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Ver la cotización" })).toHaveAttribute("href", QUOTE);
  });

  it("sin forma de pago o sin entrega, dice qué falta y lleva el foco ahí", async () => {
    const cart = fakeCart({ quotes: [priced()] });
    open(QUOTE, cart);

    const form = await startConfirming();
    await userEvent.click(within(form).getByRole("button", { name: "Confirmar pedido" }));

    expect(within(form).getByRole("alert")).toHaveTextContent("Escoge cómo pagas.");
    expect(within(form).getByRole("radio", { name: "Contra entrega: pagas cuando recibes" })).toHaveFocus();
    await userEvent.click(within(form).getByRole("radio", { name: "Contra entrega: pagas cuando recibes" }));
    await userEvent.click(within(form).getByRole("button", { name: "Confirmar pedido" }));
    expect(within(form).getByRole("alert")).toHaveTextContent("Escoge dónde lo recibes.");
    expect(within(form).getByRole("radio", { name: "Calle 1 # 2-3 · Neiva (tu sucursal)" })).toHaveFocus();
    expect(cart.state.confirmed).toEqual([]);
  });

  it("en otra dirección pide la dirección y un municipio de la agencia, y el recibo dice que la confirma el asesor", async () => {
    const cart = fakeCart({ quotes: [priced()] });
    open(QUOTE, cart);

    const form = await startConfirming();
    await userEvent.click(within(form).getByRole("radio", { name: "Contra entrega: pagas cuando recibes" }));
    await userEvent.click(within(form).getByRole("radio", { name: "En otra dirección" }));
    await userEvent.click(within(form).getByRole("button", { name: "Confirmar pedido" }));
    expect(within(form).getByRole("alert")).toHaveTextContent("Escribe la dirección de entrega.");
    expect(within(form).getByRole("textbox", { name: "Dirección" })).toHaveFocus();

    await userEvent.type(within(form).getByRole("textbox", { name: "Dirección" }), "Carrera 9 # 10-11");
    await userEvent.click(within(form).getByRole("button", { name: "Confirmar pedido" }));
    expect(within(form).getByRole("alert")).toHaveTextContent("Escoge el municipio.");
    const town = within(form).getByRole("combobox", { name: "Municipio" });
    expect(town).toHaveFocus();
    // Solo los que atiende la agencia de la cotización
    expect(within(town).getAllByRole("option").map((o) => o.textContent)).toEqual(["Escoge el municipio", "Neiva"]);
    await userEvent.selectOptions(town, "Neiva");
    await userEvent.type(within(form).getByRole("textbox", { name: "Nota para la entrega (opcional)" }), "Dejar con el vigilante");
    await userEvent.click(within(form).getByRole("button", { name: "Confirmar pedido" }));

    await screen.findByRole("heading", { name: "Pedido PED-2026-000045 confirmado" });
    expect(cart.state.confirmed).toEqual([
      { paymentMethod: "cash_on_delivery", deliveryType: "other_address", deliveryAddress: "Carrera 9 # 10-11", deliveryMunicipalityId: 1, deliveryNote: "Dejar con el vigilante" },
    ]);
    const receipt = screen.getByRole("region", { name: "Tu pedido" });
    expect(receipt).toHaveTextContent("EntregaCarrera 9 # 10-11 · Neiva");
    expect(receipt).toHaveTextContent("Nota: Dejar con el vigilante");
    expect(receipt).toHaveTextContent("Tu asesor confirma esta dirección antes de despachar.");
  });

  it("si ya no está cotizada, dice en qué quedó", async () => {
    const cart = fakeCart({ quotes: [priced()] });
    open(QUOTE, cart);

    const form = await startConfirming();
    cart.state.quotes[0]!.status = "cancelled";
    await userEvent.click(within(form).getByRole("radio", { name: "Contra entrega: pagas cuando recibes" }));
    await userEvent.click(within(form).getByRole("radio", { name: "Calle 1 # 2-3 · Neiva (tu sucursal)" }));
    await userEvent.click(within(form).getByRole("button", { name: "Confirmar pedido" }));

    expect(await screen.findByText("Esta cotización ya no se puede confirmar: quedó Cancelada.")).toBeInTheDocument();
    expect(screen.queryByRole("form")).not.toBeInTheDocument();
  });
});

describe("El pedido en las cotizaciones", () => {
  it("la cotización que es pedido enlaza al recibo, en el detalle y en la lista", async () => {
    const quote = priced({ status: "ordered" });
    const order = orderOf(quote);
    Object.assign(quote, { orderId: order.orderId, orderNumber: order.orderNumber });
    open(QUOTE, fakeCart({ quotes: [quote], orders: [order] }));

    expect(await screen.findByRole("link", { name: "Ver el pedido PED-2026-000045" })).toHaveAttribute("href", ORDER);
    expect(screen.queryByRole("button", { name: "Confirmar como pedido" })).not.toBeInTheDocument();
  });

  it("en Mis cotizaciones dice Pedido con su número", async () => {
    const quote = priced({ status: "ordered" });
    const order = orderOf(quote);
    Object.assign(quote, { orderId: order.orderId, orderNumber: order.orderNumber });
    open("/cotizaciones", fakeCart({ quotes: [quote], orders: [order] }));

    const row = within(await screen.findByRole("list", { name: "Tus cotizaciones" })).getAllByRole("listitem")[0]!;
    expect(row).toHaveTextContent("Pedido");
    expect(within(row).getByRole("link", { name: "PED-2026-000045" })).toHaveAttribute("href", ORDER);
  });

  it("un pedido que no existe o no es de la cuenta", async () => {
    open("/pedidos/0190b000-0000-7000-8000-000000999999", fakeCart());

    expect(await screen.findByRole("heading", { name: "No encontramos ese pedido" })).toBeInTheDocument();
  });
});

describe("Pagar por transferencia (C3)", () => {
  it("al confirmar abre la página de pago y el recibo espera el pago, hasta que la pasarela lo aprueba", async () => {
    const { popup, opener } = paymentWindow();
    const cart = fakeCart({ quotes: [priced()] });
    open(QUOTE, cart);

    const form = await startConfirming();
    await userEvent.click(within(form).getByRole("radio", { name: "Transferencia: pagas ahora por PSE" }));
    expect(form).toHaveTextContent("Se abre la página de pago de tu banco");
    await userEvent.click(within(form).getByRole("radio", { name: "Calle 1 # 2-3 · Neiva (tu sucursal)" }));
    await userEvent.click(within(form).getByRole("button", { name: "Confirmar y pagar" }));

    await screen.findByRole("heading", { name: "Pedido PED-2026-000045 confirmado" });
    expect(opener).toHaveBeenCalledTimes(1);
    await waitFor(() => expect(popup.location.href).toBe("http://localhost:4001/pay.html?id=fake_1"));
    expect(screen.getByRole("status", { name: "Pago" })).toHaveTextContent("Esperando el pago…");

    await waitFor(() => expect(realtime.destinations()).toContain(`/topic/quotes/${quoteOf(45).quoteId}`));
    cart.state.orders[0]!.payment = { state: "paid", lastAttemptStatus: "approved", paidAt: "2026-12-16T14:12:00Z" };
    realtime.send(`/topic/quotes/${quoteOf(45).quoteId}`, "quote_status_changed", { quoteId: quoteOf(45).quoteId, version: 4 });

    await waitFor(() => expect(screen.getByRole("status", { name: "Pago" })).toHaveTextContent("Pago aprobado"));
    expect(screen.queryByRole("button", { name: /Pagar/ })).not.toBeInTheDocument();
  });

  it.each([
    ["declined", "Tu banco rechazó el pago"],
    ["failed", "No se pudo procesar el pago"],
    ["cancelled", "No terminaste el pago"],
  ] as const)("con el intento %s dice qué pasó y deja pagar otra vez", async (attempt, text) => {
    const { popup } = paymentWindow();
    const order = orderOf(priced(), { paymentMethod: "bank_transfer", payment: { state: "awaiting", lastAttemptStatus: attempt, paidAt: null } });
    const cart = fakeCart({ quotes: [priced({ status: "ordered" })], orders: [order] });
    open(ORDER, cart);

    expect(await screen.findByRole("status", { name: "Pago" })).toHaveTextContent(text);
    await userEvent.click(screen.getByRole("button", { name: "Pagar otra vez" }));

    await waitFor(() => expect(popup.location.href).toBe("http://localhost:4001/pay.html?id=fake_1"));
    expect(screen.getByRole("status", { name: "Pago" })).toHaveTextContent("Esperando el pago…");
  });

  it("si el navegador no abre la ventana, deja el enlace a la página de pago", async () => {
    vi.stubGlobal("open", vi.fn(() => null));
    const order = orderOf(priced(), { paymentMethod: "bank_transfer", payment: { state: "awaiting", lastAttemptStatus: null, paidAt: null } });
    open(ORDER, fakeCart({ quotes: [priced({ status: "ordered" })], orders: [order] }));

    await userEvent.click(await screen.findByRole("button", { name: "Pagar ahora" }));

    expect(await screen.findByRole("link", { name: "Abrir la página de pago" })).toHaveAttribute("href", "http://localhost:4001/pay.html?id=fake_1");
  });
});
