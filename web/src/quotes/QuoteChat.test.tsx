import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { live } from "../notifications/liveTopics";
import { fakeCart, quoteOf } from "../test/fakeCart";
import { fakeLive } from "../test/fakeLive";
import { json, renderAt, serve } from "../test/fakeServer";
import { formatHour } from "./queries";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "online" }));

// HU-QUO-008 en la web del cliente: el chat con el asesor dentro de la cotización (12-ux-ui/quote-chat.md, C1 y C2)

type Cart = ReturnType<typeof fakeCart>;

const QUOTE = quoteOf(124).quoteId;
const PATH = `/cotizaciones/${QUOTE}`;
const TOPIC = `/topic/quotes/${QUOTE}`;
const CHAT = { name: "Chat con tu asesor" };
const BOX = { name: "Escribe un mensaje" };

const taken = (overrides = {}) => quoteOf(124, { advisorName: "Laura", takenAt: "2026-12-15T20:00:00Z", ...overrides });
const priced = () =>
  taken({ status: "priced", pricedAt: "2026-12-15T20:30:00Z", subtotalAmount: "128000.00", taxAmount: "24320.00", taxRate: "19.00", totalAmount: "152320.00" });

let realtime: ReturnType<typeof fakeLive>;

beforeEach(() => {
  realtime = fakeLive();
  realtime.connect();
});
afterEach(() => {
  live.reset();
  vi.unstubAllGlobals();
});

function open(cart: Cart) {
  return serve(async (request) => cart.handler(request));
}

const chatRegion = () => screen.findByRole("region", CHAT);

/** Los textos de la conversación, del más viejo al más nuevo. */
const texts = (region: HTMLElement) =>
  within(region)
    .getAllByRole("listitem")
    .map((item) => item.textContent ?? "");

describe("Cuándo hay chat (C1)", () => {
  it("sin tomar no hay caja para escribir: dice que podrá escribir cuando la tomen", async () => {
    open(fakeCart({ quotes: [quoteOf(124)] }));
    renderAt(PATH);

    const region = await chatRegion();
    expect(region).toHaveTextContent("Cuando un asesor tome tu solicitud, podrás escribirle aquí.");
    expect(within(region).queryByRole("textbox")).toBeNull();
  });

  it("terminada, se lee la conversación pero no se escribe", async () => {
    const cart = fakeCart({ quotes: [taken({ status: "cancelled", cancelReason: "customer_request", cancelledAt: "2026-12-15T21:00:00Z" })] });
    cart.state.chat.say("advisor", "Hola, ¿te sirve otra marca?");
    open(cart);
    renderAt(PATH);

    const region = await chatRegion();
    expect(await within(region).findByText("Hola, ¿te sirve otra marca?")).toBeInTheDocument();
    expect(region).toHaveTextContent("Esta cotización terminó. Si necesitas algo, escríbele a tu asesor por WhatsApp.");
    expect(within(region).queryByRole("textbox")).toBeNull();
    expect(within(region).queryByRole("button", { name: "Ajustar" })).toBeNull();
  });
});

describe("Conversar (C2)", () => {
  it("muestra la conversación del más viejo al más nuevo, quién escribió y a qué hora, el Visto y los del sistema", async () => {
    const cart = fakeCart({ quotes: [taken()] });
    cart.state.chat.say("system", "Un asesor tomó la solicitud.");
    cart.state.chat.say("advisor", "Hola, ¿te sirve otra marca?");
    cart.state.chat.say("customer", "Sí, la que tengan", { readAt: "2026-12-15T20:05:00Z" });
    open(cart);
    renderAt(PATH);

    const region = await chatRegion();
    await within(region).findByText("Sí, la que tengan");
    const [system, advisor, mine] = texts(region);
    expect(system).toContain("Un asesor tomó la solicitud.");
    // La hora es la del equipo: en Colombia, 3:02 p. m.
    expect(advisor).toContain(`Tu asesor, ${formatHour("2026-12-15T20:02:00Z")}`);
    expect(advisor).toContain("Hola, ¿te sirve otra marca?");
    expect(mine).toContain(`Tú, ${formatHour("2026-12-15T20:03:00Z")}`);
    expect(mine).toContain("Visto");
    // Lo de la otra persona queda leído al abrir
    await waitFor(() => expect(cart.state.chat.state.reads).toBe(1));
  });

  it("enviar: sale como Enviando…, queda enviado y la caja se vacía", async () => {
    const cart = fakeCart({ quotes: [taken()] });
    open(cart);
    renderAt(PATH);

    const region = await chatRegion();
    await userEvent.type(within(region).getByRole("textbox", BOX), "¿Cuándo me llega?");
    await userEvent.click(within(region).getByRole("button", { name: "Enviar" }));

    expect(await within(region).findByText("¿Cuándo me llega?")).toBeInTheDocument();
    await waitFor(() => expect(within(region).queryByText("Enviando…")).toBeNull());
    expect(within(region).getByRole("textbox", BOX)).toHaveValue("");
    expect(cart.state.chat.state.sent).toEqual([{ body: "¿Cuándo me llega?" }]);
  });

  it("si falla, queda con Reintentar sin perder el texto", async () => {
    const cart = fakeCart({ quotes: [taken()] });
    cart.state.chat.state.nextSend = json(500, { status: 500, code: "internal_error", title: "Error" });
    open(cart);
    renderAt(PATH);

    const region = await chatRegion();
    await userEvent.type(within(region).getByRole("textbox", BOX), "Hola");
    await userEvent.click(within(region).getByRole("button", { name: "Enviar" }));

    expect(await within(region).findByText("No se envió")).toBeInTheDocument();
    expect(within(region).getByText("Hola")).toBeInTheDocument();
    await userEvent.click(within(region).getByRole("button", { name: "Reintentar" }));
    await waitFor(() => expect(within(region).queryByText("No se envió")).toBeNull());
    expect(cart.state.chat.state.sent).toEqual([{ body: "Hola" }]);
  });

  it("Enter envía y Shift+Enter hace salto de línea", async () => {
    const cart = fakeCart({ quotes: [taken()] });
    open(cart);
    renderAt(PATH);

    const box = within(await chatRegion()).getByRole("textbox", BOX);
    await userEvent.type(box, "Hola{Shift>}{Enter}{/Shift}¿hay alguien?{Enter}");

    await waitFor(() => expect(cart.state.chat.state.sent).toEqual([{ body: "Hola\n¿hay alguien?" }]));
  });

  it("avisa cuántos caracteres quedan cerca del máximo", async () => {
    open(fakeCart({ quotes: [taken()] }));
    renderAt(PATH);

    const box = within(await chatRegion()).getByRole("textbox", BOX);
    fireEvent.change(box, { target: { value: "x".repeat(1801) } });

    expect(await screen.findByText("Te quedan 199 caracteres.")).toBeInTheDocument();
    expect(box).toHaveAttribute("maxLength", "2000");
  });

  it("el cerrado al enviar se explica", async () => {
    const cart = fakeCart({ quotes: [taken()] });
    cart.state.chat.state.nextSend = json(409, {
      status: 409,
      code: "chat_closed",
      title: "El chat está cerrado",
      detail: "Esta cotización terminó.",
      quoteStatus: "cancelled",
    });
    open(cart);
    renderAt(PATH);

    const region = await chatRegion();
    await userEvent.type(within(region).getByRole("textbox", BOX), "Hola");
    await userEvent.click(within(region).getByRole("button", { name: "Enviar" }));

    expect(await within(region).findByText("Esta cotización terminó.")).toBeInTheDocument();
  });

  it("trae los mensajes anteriores de a 30", async () => {
    const cart = fakeCart({ quotes: [taken()] });
    for (let i = 1; i <= 35; i++) cart.state.chat.say("advisor", `Mensaje ${i}`);
    open(cart);
    renderAt(PATH);

    const region = await chatRegion();
    await within(region).findByText("Mensaje 35");
    expect(within(region).queryByText("Mensaje 5")).toBeNull();
    await userEvent.click(within(region).getByRole("button", { name: "Ver mensajes anteriores" }));
    expect(await within(region).findByText("Mensaje 1")).toBeInTheDocument();
    expect(within(region).queryByRole("button", { name: "Ver mensajes anteriores" })).toBeNull();
  });
});

describe("En vivo", () => {
  it("baja al último mensaje al abrir y cuando llega otro, pero no si está leyendo los anteriores", async () => {
    // jsdom no calcula alturas: la conversación mide 500 y se ven 200
    vi.spyOn(HTMLElement.prototype, "scrollHeight", "get").mockReturnValue(500);
    vi.spyOn(HTMLElement.prototype, "clientHeight", "get").mockReturnValue(200);
    const cart = fakeCart({ quotes: [taken()] });
    cart.state.chat.say("advisor", "Hola");
    open(cart);
    renderAt(PATH);
    const region = await chatRegion();
    await within(region).findByText("Hola");
    const list = within(region).getByRole("list");
    await waitFor(() => expect(list.scrollTop).toBe(500));
    await waitFor(() => expect(realtime.destinations()).toContain(TOPIC));

    list.scrollTop = 0;
    const older = cart.state.chat.say("advisor", "¿Sigues ahí?");
    realtime.send(TOPIC, "quote_message_created", { quoteId: QUOTE, ...older });
    await within(region).findByText("¿Sigues ahí?");
    expect(list.scrollTop).toBe(0);

    list.scrollTop = 300;
    const next = cart.state.chat.say("advisor", "Ya te envío los precios.");
    realtime.send(TOPIC, "quote_message_created", { quoteId: QUOTE, ...next });
    await within(region).findByText("Ya te envío los precios.");
    await waitFor(() => expect(list.scrollTop).toBe(500));
    vi.restoreAllMocks();
  });

  it("llega el mensaje del asesor sin recargar, se anuncia y se marca leído; el propio no se repite", async () => {
    const cart = fakeCart({ quotes: [taken()] });
    open(cart);
    renderAt(PATH);
    const region = await chatRegion();
    await waitFor(() => expect(realtime.destinations()).toContain(TOPIC));

    const answer = cart.state.chat.say("advisor", "Ya te envío los precios.");
    realtime.send(TOPIC, "quote_message_created", { quoteId: QUOTE, ...answer });

    expect(await within(region).findByText("Ya te envío los precios.")).toBeInTheDocument();
    expect(screen.getByRole("status", { name: "Mensajes nuevos" })).toHaveTextContent("Tu asesor: Ya te envío los precios.");
    await waitFor(() => expect(cart.state.chat.state.reads).toBeGreaterThanOrEqual(1));

    await userEvent.type(within(region).getByRole("textbox", BOX), "Gracias{Enter}");
    await within(region).findByText("Gracias");
    const mine = cart.state.chat.state.messages.at(-1)!;
    realtime.send(TOPIC, "quote_message_created", { quoteId: QUOTE, ...mine });
    realtime.send(TOPIC, "quote_messages_read", { quoteId: QUOTE, readerType: "advisor", readAt: "2026-12-15T21:00:00Z" });

    await waitFor(() => expect(texts(region).at(-1)).toContain("Visto"));
    expect(within(region).getAllByText("Gracias")).toHaveLength(1);
  });
});

describe("Opciones rápidas (CA4)", () => {
  it("cotizada: Confirmar, Ajustar y Cancelar abren lo mismo que los botones de la página", async () => {
    open(fakeCart({ quotes: [priced()] }));
    renderAt(PATH);
    const region = await chatRegion();

    await userEvent.click(within(region).getByRole("button", { name: "Ajustar" }));
    expect(screen.getByRole("dialog", { name: "¿Ajustar las cantidades?" })).toBeInTheDocument();
    await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Volver" }));

    await userEvent.click(within(region).getByRole("button", { name: "Cancelar" }));
    expect(screen.getByRole("dialog", { name: "¿Cancelar la solicitud COT-2026-000124?" })).toBeInTheDocument();
    await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Volver" }));

    await userEvent.click(within(region).getByRole("button", { name: "Confirmar" }));
    expect(screen.queryByRole("button", { name: "Confirmar como pedido" })).toBeNull();
  });

  it("en revisión no ofrece confirmar", async () => {
    open(fakeCart({ quotes: [taken()] }));
    renderAt(PATH);
    const region = await chatRegion();

    expect(within(region).getByRole("button", { name: "Ajustar" })).toBeInTheDocument();
    expect(within(region).queryByRole("button", { name: "Confirmar" })).toBeNull();
  });

  it("Preguntar envía una pregunta lista, como ask", async () => {
    const cart = fakeCart({ quotes: [taken()] });
    open(cart);
    renderAt(PATH);
    const region = await chatRegion();

    await userEvent.click(within(region).getByRole("button", { name: "Preguntar" }));
    await userEvent.click(screen.getByRole("menuitem", { name: "¿Cuándo me llega?" }));

    await waitFor(() => expect(cart.state.chat.state.sent).toEqual([{ body: "¿Cuándo me llega?", quickAction: "ask" }]));
    expect(screen.queryByRole("menu")).toBeNull();
  });

  it("el menú de Preguntar se cierra con Escape y devuelve el foco", async () => {
    open(fakeCart({ quotes: [taken()] }));
    renderAt(PATH);
    const region = await chatRegion();

    await userEvent.click(within(region).getByRole("button", { name: "Preguntar" }));
    await waitFor(() => expect(screen.getByRole("menuitem", { name: "¿Tienen otra marca?" })).toHaveFocus());
    await userEvent.keyboard("{Escape}");

    expect(screen.queryByRole("menu")).toBeNull();
    expect(within(region).getByRole("button", { name: "Preguntar" })).toHaveFocus();
  });
});
