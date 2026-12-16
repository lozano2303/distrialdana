import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { live } from "../../notifications/liveTopics";
import { formatHour } from "../../quotes/queries";
import { fakeDesk, requestOf } from "../../test/fakeDesk";
import { fakeLive } from "../../test/fakeLive";
import { advisor, renderAt, serve } from "../../test/fakeServer";

vi.mock("../../notifications/useRealtime", () => ({ useRealtime: () => "online" }));

// Los plazos que ve el asesor (12-ux-ui/quote-deadlines.md, Q2). La hora del equipo queda fija en un día cualquiera:
// las fechas de abajo caen ese mismo día en Colombia y en UTC.

const NOW = new Date("2026-12-15T15:00:00Z");
const IN_TWO_HOURS = "2026-12-15T17:00:00Z";
const IN_TWENTY_MINUTES = "2026-12-15T15:20:00Z";
const LIST = "/panel/cotizaciones";

beforeEach(() => {
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(NOW);
  fakeLive().connect();
});
afterEach(() => {
  vi.useRealTimers();
  live.reset();
  vi.unstubAllGlobals();
});

function open(path: string, desk: ReturnType<typeof fakeDesk>) {
  serve((request) => desk.handler(request), { me: advisor });
  renderAt(path);
}

const rows = async (name: string) => within(await screen.findByRole("list", { name })).getAllByRole("listitem");

describe("Los plazos en el panel (Q2)", () => {
  it("cada pendiente dice a qué hora vence", async () => {
    open(LIST, fakeDesk([requestOf(1, { reviewExpiresAt: IN_TWO_HOURS })]));

    const [row] = await rows("Solicitudes pendientes");
    expect(row).toHaveTextContent(`vence ${formatHour(IN_TWO_HOURS)}`);
    expect(row).not.toHaveTextContent("vence pronto");
  });

  it("faltando 30 minutos o menos, lo resalta y dice que vence pronto", async () => {
    open(LIST, fakeDesk([requestOf(1, { reviewExpiresAt: IN_TWENTY_MINUTES })]));

    const [row] = await rows("Solicitudes pendientes");
    const soon = within(row!).getByText(`vence pronto, ${formatHour(IN_TWENTY_MINUTES)}`);
    expect(soon.tagName).toBe("STRONG");
  });

  it("en Mías, la cotizada dice hasta cuándo tiene el cliente", async () => {
    open(
      LIST,
      fakeDesk([
        requestOf(1, { advisorName: "Laura", reviewExpiresAt: IN_TWO_HOURS }),
        requestOf(2, { advisorName: "Laura", status: "priced", totalAmount: "152320.00", offerExpiresAt: IN_TWO_HOURS }),
      ]),
    );
    await userEvent.click(await screen.findByRole("tab", { name: /Mías/ }));

    const mine = await rows("Mis solicitudes");
    const inReview = mine.find((row) => row.textContent?.includes("COT-2026-000001"))!;
    const priced = mine.find((row) => row.textContent?.includes("COT-2026-000002"))!;
    expect(inReview).toHaveTextContent(`vence ${formatHour(IN_TWO_HOURS)}`);
    expect(priced).toHaveTextContent(`el cliente tiene hasta las ${formatHour(IN_TWO_HOURS)}`);
  });

  it("al ponerle precios, dice hasta qué hora tiene", async () => {
    const quote = requestOf(1, { advisorName: "Laura", takenAt: "2026-12-15T14:50:00Z", reviewExpiresAt: IN_TWO_HOURS });
    open(`${LIST}/${quote.quoteId}`, fakeDesk([quote]));

    expect(await screen.findByText(`Ponle precios antes de las ${formatHour(IN_TWO_HOURS)} o se cancela.`)).toBeInTheDocument();
  });

  it("si vence otro día, dice el día", async () => {
    const tomorrow = "2026-12-16T13:00:00Z";
    const quote = requestOf(1, { advisorName: "Laura", takenAt: "2026-12-15T14:50:00Z", reviewExpiresAt: tomorrow });
    open(`${LIST}/${quote.quoteId}`, fakeDesk([quote]));

    expect(await screen.findByText(/^Ponle precios antes del 16 dic 2026, .+ o se cancela\.$/)).toBeInTheDocument();
  });

  it("vencida, dice por qué se canceló", async () => {
    const quote = requestOf(1, { status: "cancelled", cancelReason: "review_expired", cancelledAt: IN_TWENTY_MINUTES });
    open(`${LIST}/${quote.quoteId}`, fakeDesk([quote]));

    expect(await screen.findByText("Venció sin precios.")).toBeInTheDocument();
  });
});
