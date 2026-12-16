import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { live } from "../../notifications/liveTopics";
import { orderOf } from "../../test/fakeCart";
import { fakeDesk, requestOf } from "../../test/fakeDesk";
import { fakeLive } from "../../test/fakeLive";
import { advisor, renderAt, serve } from "../../test/fakeServer";

vi.mock("../../notifications/useRealtime", () => ({ useRealtime: () => "online" }));

// Lo que ve el asesor cuando su cotización ya es pedido (12-ux-ui/quote-confirm.md, C4)

const ordered = (advisorName = "Laura") => {
  const quote = requestOf(45, {
    status: "ordered",
    advisorName,
    takenAt: "2026-12-16T13:25:00Z",
    pricedAt: "2026-12-16T13:32:00Z",
    subtotalAmount: "128000.00",
    taxAmount: "24320.00",
    totalAmount: "152320.00",
  });
  return quote;
};
const PATH = `/panel/cotizaciones/${requestOf(45).quoteId}`;
let realtime: ReturnType<typeof fakeLive>;

beforeEach(() => {
  realtime = fakeLive();
  realtime.connect();
});
afterEach(() => {
  live.reset();
  vi.unstubAllGlobals();
});

/** La cotización que es pedido, con su pedido. */
function open(order: Partial<ReturnType<typeof orderOf>>, advisorName = "Laura") {
  const quote = ordered(advisorName);
  const full = orderOf(quote, { advisorName, ...order });
  Object.assign(quote, { orderId: full.orderId, orderNumber: full.orderNumber });
  const desk = fakeDesk([quote], [full]);
  serve((request) => desk.handler(request), { me: advisor });
  renderAt(PATH);
  return desk;
}

describe("El pedido en el panel (C4)", () => {
  it("con transferencia sin pagar y otra dirección, el asesor la confirma", async () => {
    const desk = open({
      paymentMethod: "bank_transfer",
      payment: { state: "awaiting", lastAttemptStatus: "pending", paidAt: null },
      deliveryType: "other_address",
      deliveryAddress: "Carrera 9 # 10-11",
      deliveryMunicipalityName: "Neiva, Huila",
      deliveryNote: "Dejar con el vigilante",
      deliveryConfirmed: false,
    });

    const order = await screen.findByRole("region", { name: "Pedido PED-2026-000045" });
    expect(screen.getByText("Pedido")).toBeInTheDocument();
    expect(order).toHaveTextContent(/confirmado el 16 dic 2026/);
    expect(order).toHaveTextContent("PagoTransferencia · pendiente de pago");
    expect(order).toHaveTextContent("No se despacha hasta que se apruebe el pago.");
    expect(order).toHaveTextContent("EntregaOtra dirección: Carrera 9 # 10-11 · Neiva");
    expect(order).toHaveTextContent("Nota: Dejar con el vigilante");
    expect(order).toHaveTextContent("Sin confirmar: habla con el cliente antes de despachar.");

    await userEvent.click(within(order).getByRole("button", { name: "Confirmar dirección" }));

    await waitFor(() => expect(order).toHaveTextContent(/Dirección confirmada el 16 dic 2026/));
    expect(desk.state.confirmedAddresses).toEqual([orderOf(ordered()).orderId]);
    expect(within(order).queryByRole("button", { name: "Confirmar dirección" })).not.toBeInTheDocument();
  });

  it("contra entrega a la sucursal no tiene nada que confirmar", async () => {
    open({});

    const order = await screen.findByRole("region", { name: "Pedido PED-2026-000045" });
    expect(order).toHaveTextContent("PagoContra entrega");
    expect(order).toHaveTextContent("EntregaDirección registrada: Calle 1 # 2-3 · Neiva");
    expect(within(order).queryByRole("button")).not.toBeInTheDocument();
    // Los renglones y los totales, para digitarlo en el ERP
    expect(screen.getByRole("region", { name: "Totales" })).toHaveTextContent("Total$ 152.320");
  });

  it("cuando la pasarela aprueba el pago, lo ve sin recargar", async () => {
    const desk = open({ paymentMethod: "bank_transfer", payment: { state: "awaiting", lastAttemptStatus: "pending", paidAt: null } });

    const order = await screen.findByRole("region", { name: "Pedido PED-2026-000045" });
    expect(order).toHaveTextContent("Transferencia · pendiente de pago");
    await waitFor(() => expect(realtime.destinations()).toContain(`/topic/quotes/${requestOf(45).quoteId}`));
    desk.state.orders[0]!.payment = { state: "paid", lastAttemptStatus: "approved", paidAt: "2026-12-16T14:12:00Z" };
    realtime.send(`/topic/quotes/${requestOf(45).quoteId}`, "quote_status_changed", { quoteId: requestOf(45).quoteId, version: 5 });

    await waitFor(() => expect(order).toHaveTextContent(/Transferencia · pagado el 16 dic 2026/));
  });

  it("otro asesor lo ve, pero no confirma la dirección", async () => {
    open({ deliveryType: "other_address", deliveryAddress: "Carrera 9 # 10-11", deliveryMunicipalityName: "Neiva, Huila", deliveryConfirmed: false }, "Pedro");

    const order = await screen.findByRole("region", { name: "Pedido PED-2026-000045" });
    expect(order).toHaveTextContent("Sin confirmar");
    expect(within(order).queryByRole("button", { name: "Confirmar dirección" })).not.toBeInTheDocument();
  });
});
