import { screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { live } from "../notifications/liveTopics";
import { fakeCart, quoteOf } from "../test/fakeCart";
import { fakeLive } from "../test/fakeLive";
import { renderAt, serve } from "../test/fakeServer";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "online" }));

// Lo que ve el cliente cuando el asesor toma su solicitud y le pone precios (12-ux-ui/quote-pricing.md, P4)

const priced = (overrides = {}) =>
  quoteOf(124, {
    status: "priced",
    advisorName: "Laura",
    takenAt: "2026-12-15T20:25:00Z",
    pricedAt: "2026-12-15T20:32:00Z",
    subtotalAmount: "128000.00",
    taxAmount: "24320.00",
    totalAmount: "152320.00",
    taxRate: "19.00",
    items: [
      { quoteItemId: 1240, presentationId: "0190a000-0000-7000-8000-0000000000a1", reference: "REF-0001", description: "Galletas de avena", unitsPerBox: 12, boxes: 2, pricePerBox: "45000.00", lineTotal: "90000.00" },
      { quoteItemId: 1241, presentationId: "0190a000-0000-7000-8000-0000000000a3", reference: "REF-0003", description: "Jabón de barra", unitsPerBox: 50, boxes: 1, pricePerBox: "38000.00", lineTotal: "38000.00" },
    ],
    ...overrides,
  });
const PATH = `/cotizaciones/${quoteOf(124).quoteId}`;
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
  renderAt(path);
}

describe("Lo que ve el cliente (P4)", () => {
  it("cuando la tomaron, dice quién la revisa", async () => {
    open(PATH, fakeCart({ quotes: [quoteOf(124, { advisorName: "Laura", takenAt: "2026-12-15T20:25:00Z" })] }));

    expect(await screen.findByText("Laura está revisando tu solicitud.")).toBeInTheDocument();
    expect(screen.getByText("Esperando al asesor")).toBeInTheDocument();
  });

  it("con precios, muestra cada renglón, el subtotal, el IVA con su porcentaje y el total", async () => {
    open(PATH, fakeCart({ quotes: [priced()] }));

    expect(await screen.findByText("Cotizada")).toBeInTheDocument();
    expect(screen.getByText(/Te atiende Laura · cotizada el 15 dic 2026/)).toBeInTheDocument();
    const oats = within(screen.getByRole("list", { name: "Productos de la cotización" })).getAllByRole("listitem")[0]!;
    expect(oats).toHaveTextContent("2 × $ 45.000");
    expect(oats).toHaveTextContent("$ 90.000");
    const totals = screen.getByRole("region", { name: "Totales" });
    expect(totals).toHaveTextContent("Subtotal$ 128.000");
    expect(totals).toHaveTextContent("IVA 19 %$ 24.320");
    expect(totals).toHaveTextContent("Total$ 152.320");
    expect(screen.getByText("Pronto podrás confirmarla aquí. Si la necesitas ya, escríbele a tu asesor.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Cancelar solicitud" })).toBeInTheDocument();
  });

  it("en Mis cotizaciones, el total donde decía que espera al asesor", async () => {
    open("/cotizaciones", fakeCart({ quotes: [priced()] }));

    const row = within(await screen.findByRole("list", { name: "Tus cotizaciones" })).getAllByRole("listitem")[0]!;
    expect(row).toHaveTextContent("Cotizada");
    expect(row).toHaveTextContent("$ 152.320");
  });

  it("cuando el asesor le pone precios, se ve sin recargar", async () => {
    const cart = fakeCart({ quotes: [quoteOf(124, { advisorName: "Laura", takenAt: "2026-12-15T20:25:00Z" })] });
    open(PATH, cart);

    await screen.findByText("Laura está revisando tu solicitud.");
    await waitFor(() => expect(realtime.destinations()).toContain(`/topic/quotes/${quoteOf(124).quoteId}`));
    cart.state.quotes[0] = priced();
    realtime.send(`/topic/quotes/${quoteOf(124).quoteId}`, "quote_status_changed", { quoteId: quoteOf(124).quoteId, version: 2 });

    expect(await screen.findByText("Cotizada")).toBeInTheDocument();
    expect(screen.getByRole("region", { name: "Totales" })).toHaveTextContent("Total$ 152.320");
  });
});
