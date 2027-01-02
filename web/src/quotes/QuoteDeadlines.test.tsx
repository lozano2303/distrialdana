import { screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { live } from "../notifications/liveTopics";
import { fakeCart, quoteOf } from "../test/fakeCart";
import { fakeLive } from "../test/fakeLive";
import { renderAt, serve } from "../test/fakeServer";
import { formatMoment } from "./queries";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "online" }));

// Los plazos que ve el cliente (12-ux-ui/quote-deadlines.md, Q1)

const REVIEW = "2026-12-14T20:20:00Z";
const OFFER = "2026-12-14T22:00:00Z";
const PATH = `/cotizaciones/${quoteOf(124).quoteId}`;
const priced = (overrides = {}) =>
  quoteOf(124, {
    status: "priced",
    advisorName: "Laura",
    pricedAt: "2026-12-14T19:00:00Z",
    totalAmount: "152320.00",
    offerExpiresAt: OFFER,
    ...overrides,
  });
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

describe("Los plazos del cliente (Q1)", () => {
  it("en revisión, dice hasta cuándo puede esperar la respuesta", async () => {
    open(PATH, fakeCart({ quotes: [quoteOf(124, { reviewExpiresAt: REVIEW })] }));

    expect(
      await screen.findByText(
        `Un asesor la revisa en horario laboral. Si no alcanzamos a responderte antes del ${formatMoment(REVIEW)}, se cancela y te avisamos.`,
      ),
    ).toBeInTheDocument();
  });

  it("cotizada, dice hasta cuándo puede confirmarla", async () => {
    open(PATH, fakeCart({ quotes: [priced()] }));

    expect(
      await screen.findByText(`Confírmala antes del ${formatMoment(OFFER)}. Después se cancela y tus cajas quedan libres.`),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Confirmar como pedido" })).toBeInTheDocument();
  });

  it("vencida sin precios, dice por qué se canceló", async () => {
    open(
      PATH,
      fakeCart({
        quotes: [quoteOf(124, { status: "cancelled", cancelReason: "review_expired", cancelledAt: REVIEW })],
      }),
    );

    expect(
      await screen.findByText(
        "Se canceló porque no alcanzamos a atenderla a tiempo. Tus cajas quedaron libres; puedes volver a pedirla.",
      ),
    ).toBeInTheDocument();
    expect(screen.getByText("Cancelada")).toBeInTheDocument();
  });

  it("cancelada por el asesor, dice que no recibió respuesta (HU-QUO-014)", async () => {
    open(PATH, fakeCart({ quotes: [quoteOf(124, { status: "cancelled", cancelReason: "customer_inactive", cancelledAt: REVIEW })] }));

    expect(
      await screen.findByText("Tu asesor la canceló porque no recibió respuesta. Tus cajas quedaron libres; puedes volver a pedirla."),
    ).toBeInTheDocument();
  });

  it("vencida cotizada, dice que no la confirmó a tiempo", async () => {
    open(
      PATH,
      fakeCart({ quotes: [priced({ status: "cancelled", cancelReason: "customer_no_response", cancelledAt: OFFER, offerExpiresAt: null })] }),
    );

    expect(await screen.findByText("Se canceló porque no la confirmaste a tiempo. Tus cajas quedaron libres.")).toBeInTheDocument();
  });

  it("si vence con la página abierta, cambia sola y lo anuncia sin mover el foco", async () => {
    const cart = fakeCart({ quotes: [priced()] });
    open(PATH, cart);
    const confirm = await screen.findByRole("button", { name: "Confirmar como pedido" });
    confirm.focus();

    await waitFor(() => expect(realtime.destinations()).toContain(`/topic/quotes/${quoteOf(124).quoteId}`));
    cart.state.quotes[0] = priced({ status: "cancelled", cancelReason: "customer_no_response", cancelledAt: OFFER, offerExpiresAt: null });
    realtime.send(`/topic/quotes/${quoteOf(124).quoteId}`, "quote_status_changed", { quoteId: quoteOf(124).quoteId, version: 3 });

    const reason = await screen.findByText("Se canceló porque no la confirmaste a tiempo. Tus cajas quedaron libres.");
    expect(reason.closest("[role=status]")).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Confirmar como pedido" })).not.toBeInTheDocument();
    expect(document.activeElement).toBe(document.body);
  });
});
