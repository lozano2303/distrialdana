import { act, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { live } from "../../notifications/liveTopics";
import { formatHour } from "../../quotes/queries";
import { fakeDesk, ME, requestOf } from "../../test/fakeDesk";
import { fakeLive } from "../../test/fakeLive";
import { advisor, json, renderAt, serve } from "../../test/fakeServer";

vi.mock("../../notifications/useRealtime", () => ({ useRealtime: () => "online" }));

// HU-QUO-014 en el panel: cancelar cuando el cliente no responde (12-ux-ui/quote-advisor-cancel.md, V1 y V2). Los
// mensajes falsos van uno por minuto desde las 20:01 UTC; la cotización se tomó a las 20:00.

const TAKEN = "2026-12-15T20:00:00Z";
const ASK = "Si el cliente deja de responder, escríbele. Podrás cancelarla 15 minutos después.";
const BUTTON = { name: "Cancelar cotización" };
const from = (time: string) => `Si el cliente no responde, podrás cancelarla desde las ${formatHour(`2026-12-15T${time}:00Z`)}`;

let realtime: ReturnType<typeof fakeLive>;
let user: ReturnType<typeof userEvent.setup>;

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  vi.setSystemTime(new Date("2026-12-15T20:05:00Z"));
  user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
  realtime = fakeLive();
  realtime.connect();
});
afterEach(() => {
  vi.useRealTimers();
  live.reset();
  vi.unstubAllGlobals();
});

const mine = (overrides = {}) => requestOf(1, { advisorName: ME, takenAt: TAKEN, ...overrides });

function open(desk: ReturnType<typeof fakeDesk>) {
  serve((request) => desk.handler(request), { me: advisor });
  renderAt(`/panel/cotizaciones/${requestOf(1).quoteId}`);
}

/** El asesor escribió a las 20:01 y ya pasaron los 15 minutos. */
async function ready(overrides = {}) {
  vi.setSystemTime(new Date("2026-12-15T20:30:00Z"));
  const desk = fakeDesk([mine(overrides)]);
  desk.state.chat.say("advisor", "¿Te sirve otra marca?");
  open(desk);
  await user.click(await screen.findByRole("button", BUTTON));
  return { desk, dialog: within(await screen.findByRole("dialog", { name: "¿Cancelar COT-2026-000001?" })) };
}

describe("Cuándo puede cancelar (V1)", () => {
  it("si no le ha escrito, dice que primero le escriba", async () => {
    const desk = fakeDesk([mine()]);
    desk.state.chat.say("customer", "¿Tienen otra marca?");
    open(desk);

    expect(await screen.findByText(ASK)).toBeInTheDocument();
    expect(screen.queryByRole("button", BUTTON)).toBeNull();
  });

  it("cuenta desde el primer mensaje sin contestar, y el botón aparece solo", async () => {
    const desk = fakeDesk([mine()]);
    desk.state.chat.say("customer", "Hola");
    desk.state.chat.say("advisor", "¿Te sirve otra marca?");
    desk.state.chat.say("advisor", "¿Sigues ahí?");
    open(desk);

    expect(await screen.findByText(from("20:17"))).toBeInTheDocument();
    expect(screen.queryByRole("button", BUTTON)).toBeNull();

    await act(() => vi.advanceTimersByTimeAsync(12 * 60_000 + 1_000));
    expect(screen.getByRole("button", BUTTON)).toBeInTheDocument();
    expect(screen.getByText("El cliente no ha respondido en 15 minutos.")).toBeInTheDocument();
  });

  it("si el cliente contesta en vivo, el botón se va", async () => {
    vi.setSystemTime(new Date("2026-12-15T20:30:00Z"));
    const desk = fakeDesk([mine()]);
    desk.state.chat.say("advisor", "¿Te sirve otra marca?");
    open(desk);
    expect(await screen.findByRole("button", BUTTON)).toBeInTheDocument();

    const quoteId = requestOf(1).quoteId;
    realtime.send(`/topic/quotes/${quoteId}`, "quote_message_created", { quoteId, ...desk.state.chat.say("customer", "Sí") });

    expect(await screen.findByText(ASK)).toBeInTheDocument();
    expect(screen.queryByRole("button", BUTTON)).toBeNull();
  });

  it("lo que se escribió antes de tomarla no cuenta", async () => {
    vi.setSystemTime(new Date("2026-12-15T20:30:00Z"));
    const desk = fakeDesk([mine({ takenAt: "2026-12-15T20:10:00Z" })]);
    desk.state.chat.say("advisor", "Lo escribió otro asesor");
    open(desk);

    expect(await screen.findByText(ASK)).toBeInTheDocument();
  });

  it("terminada, o tomada por otro, no dice nada", async () => {
    const desk = fakeDesk([mine({ status: "cancelled", cancelReason: "customer_request", cancelledAt: TAKEN })]);
    desk.state.chat.say("advisor", "¿Te sirve otra marca?");
    open(desk);

    expect(await screen.findByText("¿Te sirve otra marca?")).toBeInTheDocument();
    expect(screen.queryByText(ASK)).toBeNull();
    expect(screen.queryByText(/podrás cancelarla/)).toBeNull();
    expect(screen.queryByRole("button", BUTTON)).toBeNull();
  });
});

describe("Cancelar (V2)", () => {
  it("empieza en Volver, pide el motivo y cancela por inactividad", async () => {
    const { desk, dialog } = await ready();
    expect(dialog.getByRole("button", { name: "Volver" })).toHaveFocus();

    await user.click(dialog.getByRole("button", BUTTON));
    const inactive = dialog.getByRole("radio", { name: "El cliente no respondió" });
    expect(dialog.getByText("Escoge un motivo.")).toBeInTheDocument();
    expect(inactive).toHaveFocus();
    expect(dialog.getByRole("radiogroup")).toHaveAccessibleDescription("Escoge un motivo.");
    expect(desk.state.cancelled).toEqual([]);

    await user.click(inactive);
    expect(dialog.queryByText("Escoge un motivo.")).toBeNull();
    expect(dialog.queryByRole("textbox")).toBeNull();
    await user.click(dialog.getByRole("button", BUTTON));

    expect(await screen.findByText("La cancelaste: el cliente no respondió.")).toBeInTheDocument();
    expect(desk.state.cancelled).toEqual([{ reason: "customer_inactive" }]);
    expect(screen.queryByRole("dialog")).toBeNull();
    await waitFor(() => expect(screen.getByText("Cancelada")).toHaveFocus());
    expect(screen.queryByRole("textbox", { name: "Escribe un mensaje" })).toBeNull();
  });

  it("con posible orden falsa avisa que suma y manda la nota", async () => {
    const { desk, dialog } = await ready({ status: "priced", pricedAt: TAKEN, subtotalAmount: "1000.00", taxAmount: "190.00", totalAmount: "1190.00" });

    await user.click(dialog.getByRole("radio", { name: "Posible orden falsa" }));
    expect(dialog.getByText("Suma al contador de abuso del cliente. El cliente no ve este motivo.")).toBeInTheDocument();
    const note = dialog.getByRole("textbox", { name: "¿Qué viste? (opcional)" });
    expect(note).toHaveAttribute("maxlength", "250");
    await user.type(note, "  El teléfono no existe. ");
    await user.click(dialog.getByRole("button", BUTTON));

    expect(await screen.findByText("La cancelaste: posible orden falsa.")).toBeInTheDocument();
    expect(desk.state.cancelled).toEqual([{ reason: "possible_false_order", note: "El teléfono no existe." }]);
  });

  it("la nota escrita no se manda si al final era inactividad", async () => {
    const { desk, dialog } = await ready();
    await user.click(dialog.getByRole("radio", { name: "Posible orden falsa" }));
    await user.type(dialog.getByRole("textbox"), "Algo");
    await user.click(dialog.getByRole("radio", { name: "El cliente no respondió" }));
    await user.click(dialog.getByRole("button", BUTTON));

    await waitFor(() => expect(desk.state.cancelled).toEqual([{ reason: "customer_inactive" }]));
  });

  it("si el cliente respondió en el camino, no cancela y muestra el mensaje", async () => {
    const { desk, dialog } = await ready();
    desk.state.beforeNext = () => void desk.state.chat.say("customer", "Aquí estoy");
    await user.click(dialog.getByRole("radio", { name: "El cliente no respondió" }));
    await user.click(dialog.getByRole("button", BUTTON));

    expect(await screen.findByText("El cliente respondió. Revisa el chat.")).toBeInTheDocument();
    expect(await screen.findByText("Aquí estoy")).toBeInTheDocument();
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(screen.getByText("Tomada por ti")).toBeInTheDocument();
  });

  it("si terminó en el camino, dice en qué quedó", async () => {
    const { desk, dialog } = await ready();
    desk.state.beforeNext = () => void Object.assign(desk.state.quotes[0]!, { status: "cancelled", cancelReason: "customer_request", cancelledAt: TAKEN });
    await user.click(dialog.getByRole("radio", { name: "El cliente no respondió" }));
    await user.click(dialog.getByRole("button", BUTTON));

    expect(await screen.findByText("El cliente canceló esta solicitud.")).toBeInTheDocument();
    expect(await screen.findByText("Cancelada")).toBeInTheDocument();
  });

  it("si el reloj del equipo va adelantado, dice desde cuándo puede", async () => {
    const { desk, dialog } = await ready();
    const detail = "Dale 15 minutos al cliente para contestar tu mensaje.";
    desk.state.nextCancel = json(409, {
      status: 409,
      code: "customer_not_inactive",
      title: "Todavía puede responder",
      detail,
      cancellableAt: "2026-12-15T20:40:00Z",
    });
    await user.click(dialog.getByRole("radio", { name: "El cliente no respondió" }));
    await user.click(dialog.getByRole("button", BUTTON));

    expect(
      await screen.findByText(`El cliente todavía puede responder. Podrás cancelarla desde las ${formatHour("2026-12-15T20:40:00Z")}`),
    ).toBeInTheDocument();
    expect(screen.queryByRole("dialog")).toBeNull();
  });

  it("si falla la conexión, el diálogo sigue abierto con el motivo", async () => {
    const { desk, dialog } = await ready();
    desk.state.nextCancel = json(500, { status: 500, code: "internal_error", title: "Algo falló", detail: "Inténtalo otra vez." });
    await user.click(dialog.getByRole("radio", { name: "Posible orden falsa" }));
    await user.click(dialog.getByRole("button", BUTTON));

    expect(await dialog.findByText("Inténtalo otra vez.")).toBeInTheDocument();
    expect(dialog.getByRole("radio", { name: "Posible orden falsa" })).toBeChecked();
  });
});

it("cotizada, si el cliente la cancela en otro lado, el detalle cambia solo", async () => {
  const desk = fakeDesk([mine({ status: "priced", pricedAt: TAKEN, subtotalAmount: "1000.00", taxAmount: "190.00", totalAmount: "1190.00" })]);
  open(desk);
  expect(await screen.findByText("Cotizada")).toBeInTheDocument();
  const quoteId = requestOf(1).quoteId;
  await waitFor(() => expect(realtime.destinations()).toContain(`/topic/quotes/${quoteId}`));

  Object.assign(desk.state.quotes[0]!, { status: "cancelled", cancelReason: "customer_request", cancelledAt: TAKEN });
  realtime.send(`/topic/quotes/${quoteId}`, "quote_status_changed", { quoteId, version: 5 });

  expect(await screen.findByText("Cancelada")).toBeInTheDocument();
});

it("el administrador ve quién y por qué la canceló", async () => {
  const desk = fakeDesk([
    requestOf(1, { advisorName: "Pedro", takenAt: TAKEN, status: "cancelled", cancelReason: "possible_false_order", cancelledAt: TAKEN }),
  ]);
  open(desk);

  expect(await screen.findByText("La canceló el asesor: posible orden falsa.")).toBeInTheDocument();
});
