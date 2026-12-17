import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { live } from "../../notifications/liveTopics";
import { fakeDesk, ME, requestOf } from "../../test/fakeDesk";
import { fakeLive } from "../../test/fakeLive";
import { advisor, renderAt, serve } from "../../test/fakeServer";

vi.mock("../../notifications/useRealtime", () => ({ useRealtime: () => "online" }));

// HU-QUO-008 en el panel: el chat del asesor que tomó la cotización, al lado de los precios (12-ux-ui/quote-chat.md, C3)

const CHAT = { name: "Chat con el cliente" };

beforeEach(() => {
  fakeLive().connect();
});
afterEach(() => {
  live.reset();
  vi.unstubAllGlobals();
});

function open(desk: ReturnType<typeof fakeDesk>, number: number) {
  serve((request) => desk.handler(request), { me: advisor });
  renderAt(`/panel/cotizaciones/${requestOf(number).quoteId}`);
}

describe("El chat del asesor (C3)", () => {
  it("quien la tomó conversa al lado de los precios, sin opciones rápidas", async () => {
    const desk = fakeDesk([requestOf(1, { advisorName: ME, takenAt: "2026-12-15T20:00:00Z" })]);
    desk.state.chat.say("customer", "¿Tienen otra marca?");
    open(desk, 1);

    const region = await screen.findByRole("region", CHAT);
    expect(await within(region).findByText("¿Tienen otra marca?")).toBeInTheDocument();
    expect(within(region).getAllByRole("listitem")[0]).toHaveTextContent("Cliente,");
    expect(screen.getByRole("button", { name: "Enviar cotización" })).toBeInTheDocument();
    expect(within(region).queryByRole("button", { name: "Preguntar" })).toBeNull();
    expect(within(region).queryByRole("button", { name: "Ajustar" })).toBeNull();

    await userEvent.type(within(region).getByRole("textbox", { name: "Escribe un mensaje" }), "Sí, la de la casa.{Enter}");

    await waitFor(() => expect(desk.state.chat.state.sent).toEqual([{ body: "Sí, la de la casa." }]));
    expect(await within(region).findByText("Sí, la de la casa.")).toBeInTheDocument();
    await waitFor(() => expect(desk.state.chat.state.reads).toBeGreaterThanOrEqual(1));
  });

  it("los demás no ven el chat: ni sin tomar ni tomada por otro", async () => {
    open(fakeDesk([requestOf(1), requestOf(2, { advisorName: "Pedro", takenAt: "2026-12-15T20:00:00Z" })]), 1);
    expect(await screen.findByRole("button", { name: "Tomar COT-2026-000001" })).toBeInTheDocument();
    expect(screen.queryByRole("region", CHAT)).toBeNull();
  });

  it("tomada por otro asesor, tampoco", async () => {
    open(fakeDesk([requestOf(2, { advisorName: "Pedro", takenAt: "2026-12-15T20:00:00Z" })]), 2);
    expect(await screen.findByText("Tomada por Pedro")).toBeInTheDocument();
    expect(screen.queryByRole("region", CHAT)).toBeNull();
  });
});
