import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { live } from "../../notifications/liveTopics";
import { fakeDesk, requestOf } from "../../test/fakeDesk";
import { fakeLive } from "../../test/fakeLive";
import { admin, advisor, renderAt, serve } from "../../test/fakeServer";

vi.mock("../../notifications/useRealtime", () => ({ useRealtime: () => "online" }));

// HU-QUO-003 en la web: pendientes, tomar, poner precios y devolver (12-ux-ui/quote-pricing.md)

type Desk = ReturnType<typeof fakeDesk>;
const LIST = "/panel/cotizaciones";
const REQUESTS = "/user/queue/quote-requests";
const first = requestOf(1);
const second = requestOf(2, { customerName: "Minimercado Ejemplo", totalBoxes: 14, totalItems: 5, branch: { customerId: "0190a000-0000-7000-8000-00000000c002", address: "Carrera 4 # 5-6", municipalityName: "Neiva" } });
let realtime: ReturnType<typeof fakeLive>;

beforeEach(() => {
  realtime = fakeLive();
  realtime.connect();
});
afterEach(() => {
  live.reset();
  vi.unstubAllGlobals();
});

function open(path: string, desk: Desk, me = advisor) {
  const calls = serve((request) => desk.handler(request), { me });
  const router = renderAt(path);
  const asked = (view: string) => calls.filter((c) => c.method === "GET" && new URL(c.url).searchParams.get("view") === view).length;
  return { router, calls, asked };
}

const price = (product: string) => screen.getByRole("textbox", { name: `Precio por caja de ${product}` });

describe("Pendientes (P1)", () => {
  it("muestra las sin tomar de su agencia, la más vieja primero, con el cliente, las cajas y los productos", async () => {
    open(LIST, fakeDesk([second, first]));

    const list = await screen.findByRole("list", { name: "Solicitudes pendientes" });
    const rows = within(list).getAllByRole("listitem");
    expect(rows.map((row) => within(row).getByRole("link").textContent)).toEqual(["COT-2026-000001", "COT-2026-000002"]);
    expect(rows[0]).toHaveTextContent("Tienda de Ejemplo · 3 cajas · 2 productos");
    expect(rows[0]).toHaveTextContent("Calle 1 # 2-3 · Neiva");
    expect(screen.getByRole("tab", { name: "Pendientes (2)" })).toHaveAttribute("aria-selected", "true");
  });

  it("se actualiza sola cuando llega una nueva o la toma otro, y lo anuncia sin mover el foco", async () => {
    const desk = fakeDesk([first]);
    const { asked } = open(LIST, desk);
    await screen.findByText("COT-2026-000001");
    await waitFor(() => expect(realtime.destinations()).toContain(REQUESTS));
    const before = asked("pending");

    desk.state.quotes.push(requestOf(2, { customerName: "Minimercado Ejemplo" }));
    realtime.send(REQUESTS, "quote_request_created", { quoteId: requestOf(2).quoteId, agencyId: 1 });
    expect(await screen.findByText("COT-2026-000002")).toBeInTheDocument();
    expect(asked("pending")).toBeGreaterThan(before);

    desk.state.quotes[0]!.advisorName = "Pedro";
    realtime.send(REQUESTS, "quote_request_taken", { quoteId: first.quoteId, agencyId: 1 });
    await waitFor(() => expect(screen.queryByText("COT-2026-000001")).not.toBeInTheDocument());
    expect(screen.getByRole("status")).toHaveTextContent("Las pendientes cambiaron.");
  });

  it("Mías tiene las que tomó", async () => {
    open(LIST, fakeDesk([first, requestOf(2, { advisorName: "Laura" })]));

    await userEvent.click(await screen.findByRole("tab", { name: /Mías/ }));

    const list = await screen.findByRole("list", { name: "Mis solicitudes" });
    expect(within(list).getAllByRole("listitem")).toHaveLength(1);
    expect(list).toHaveTextContent("COT-2026-000002");
  });

  it("el administrador las ve, pero no las toma ni tiene Mías", async () => {
    open(LIST, fakeDesk([first]), admin);

    expect(await screen.findByText("COT-2026-000001")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Tomar/ })).not.toBeInTheDocument();
    expect(screen.queryByRole("tab", { name: /Mías/ })).not.toBeInTheDocument();
  });

  it("el inicio del panel dice cuántas tiene pendientes", async () => {
    open("/panel", fakeDesk([first, second]));

    const card = await screen.findByRole("link", { name: /Cotizaciones Las solicitudes/ });
    await waitFor(() => expect(card).toHaveTextContent("2 pendientes"));
  });
});

describe("Tomar (P2)", () => {
  it("la deja a su nombre, abre el formulario y lleva el foco al primer precio", async () => {
    const desk = fakeDesk([first]);
    const { router } = open(LIST, desk);

    await userEvent.click(await screen.findByRole("button", { name: "Tomar COT-2026-000001" }));

    await waitFor(() => expect(router.state.location.pathname).toBe(`${LIST}/${first.quoteId}`));
    expect(await screen.findByText("Tomada por ti")).toBeInTheDocument();
    await waitFor(() => expect(price("Galletas de avena")).toHaveFocus());
    expect(desk.state.quotes[0]!.advisorName).toBe("Laura");
  });

  it("antes de tomarla, el detalle ya muestra el cliente y los productos", async () => {
    open(`${LIST}/${first.quoteId}`, fakeDesk([first]));

    expect(await screen.findByRole("heading", { name: "COT-2026-000001" })).toBeInTheDocument();
    expect(screen.getByText(/Tienda de Ejemplo/)).toBeInTheDocument();
    expect(screen.getByText("Jabón de barra")).toBeInTheDocument();
    expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Tomar COT-2026-000001" })).toBeInTheDocument();
  });

  it("si otro la tomó un instante antes, dice quién y la quita de la lista", async () => {
    const desk = fakeDesk([first, second]);
    open(LIST, desk);

    await screen.findByText("COT-2026-000001");
    desk.state.beforeNext = () => (desk.state.quotes[0]!.advisorName = "Pedro");
    await userEvent.click(screen.getByRole("button", { name: "Tomar COT-2026-000001" }));

    expect(await screen.findByText("Pedro ya tomó esta solicitud.")).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText("COT-2026-000001")).not.toBeInTheDocument());
    expect(screen.getByText("COT-2026-000002")).toBeInTheDocument();
  });

  it("si el cliente la canceló, lo dice", async () => {
    const desk = fakeDesk([first]);
    open(LIST, desk);

    await screen.findByText("COT-2026-000001");
    desk.state.beforeNext = () => (desk.state.quotes[0]!.status = "cancelled");
    await userEvent.click(screen.getByRole("button", { name: "Tomar COT-2026-000001" }));

    expect(await screen.findByText("El cliente canceló esta solicitud.")).toBeInTheDocument();
  });
});

describe("Poner precios (P3)", () => {
  const taken = () => fakeDesk([requestOf(1, { advisorName: "Laura", takenAt: "2026-12-15T13:05:00Z" })]);

  it("calcula mientras escribe y envía con la versión, después de confirmar con el total", async () => {
    const desk = taken();
    open(`${LIST}/${first.quoteId}`, desk);

    await userEvent.type(await screen.findByRole("textbox", { name: "Precio por caja de Galletas de avena" }), "45000");
    expect(screen.getByTestId(`line-${first.items[0]!.quoteItemId}`)).toHaveTextContent("$ 90.000");
    await userEvent.type(price("Jabón de barra"), "38000");
    const totals = screen.getByRole("region", { name: "Totales" });
    expect(totals).toHaveTextContent("Subtotal$ 128.000");
    expect(totals).toHaveTextContent("IVA 19 %$ 24.320");
    expect(totals).toHaveTextContent("Total$ 152.320");
    expect(within(totals).getByText("$ 152.320").closest("[aria-live]")).toHaveAttribute("aria-live", "polite");

    await userEvent.click(screen.getByRole("button", { name: "Enviar cotización" }));
    const dialog = await screen.findByRole("dialog");
    expect(dialog).toHaveTextContent(
      "¿Enviar la cotización a Tienda de Ejemplo por $ 152.320? El cliente la verá enseguida y ya no podrás cambiar los precios.",
    );
    expect(desk.state.priced).toHaveLength(0);
    await userEvent.click(within(dialog).getByRole("button", { name: "Enviar cotización" }));

    const status = await screen.findByText("Cotizada");
    await waitFor(() => expect(status).toHaveFocus());
    expect(desk.state.priced).toEqual([
      {
        ifMatch: '"1"',
        body: { items: [{ quoteItemId: 10, pricePerBox: "45000.00" }, { quoteItemId: 11, pricePerBox: "38000.00" }] },
      },
    ]);
    // Ya no hay precios por escribir; queda el chat
    expect(screen.queryByRole("textbox", { name: /^Precio por caja/ })).not.toBeInTheDocument();
    expect(screen.getByText("$ 152.320")).toBeInTheDocument();
  });

  it("si falta un precio dice cuál, lleva el foco ahí y no envía nada", async () => {
    const desk = taken();
    open(`${LIST}/${first.quoteId}`, desk);

    await userEvent.type(await screen.findByRole("textbox", { name: "Precio por caja de Galletas de avena" }), "45000");
    await userEvent.click(screen.getByRole("button", { name: "Enviar cotización" }));

    expect(await screen.findByText("Falta el precio de Jabón de barra.")).toBeInTheDocument();
    expect(price("Jabón de barra")).toHaveFocus();
    expect(price("Jabón de barra")).toHaveAttribute("aria-invalid", "true");
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(desk.state.priced).toHaveLength(0);
  });

  it("solo deja pesos enteros mayores que cero", async () => {
    open(`${LIST}/${first.quoteId}`, taken());

    await userEvent.type(await screen.findByRole("textbox", { name: "Precio por caja de Galletas de avena" }), "0");
    await userEvent.type(price("Jabón de barra"), "38.000,50");
    await userEvent.click(screen.getByRole("button", { name: "Enviar cotización" }));

    expect(await screen.findByText("El precio de Galletas de avena debe ser mayor que cero.")).toBeInTheDocument();
    expect(price("Galletas de avena")).toHaveFocus();
    // Los puntos de miles se aceptan; los centavos no
    expect(price("Jabón de barra")).toHaveValue("38.000,50");
    await userEvent.clear(price("Galletas de avena"));
    await userEvent.type(price("Galletas de avena"), "45.000");
    await userEvent.click(screen.getByRole("button", { name: "Enviar cotización" }));
    expect(await screen.findByText("El precio de Jabón de barra va en pesos enteros, sin centavos.")).toBeInTheDocument();
  });

  it("si el cliente la canceló mientras escribía, lo dice al enviar", async () => {
    const desk = taken();
    open(`${LIST}/${first.quoteId}`, desk);

    await userEvent.type(await screen.findByRole("textbox", { name: "Precio por caja de Galletas de avena" }), "45000");
    await userEvent.type(price("Jabón de barra"), "38000");
    await userEvent.click(screen.getByRole("button", { name: "Enviar cotización" }));
    desk.state.beforeNext = () => (desk.state.quotes[0]!.status = "cancelled");
    await userEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Enviar cotización" }));

    expect(await screen.findByText("El cliente canceló esta solicitud.")).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole("textbox")).not.toBeInTheDocument());
  });

  it("si sale con precios escritos, pregunta antes", async () => {
    const { router } = open(`${LIST}/${first.quoteId}`, taken());

    await userEvent.type(await screen.findByRole("textbox", { name: "Precio por caja de Galletas de avena" }), "45000");
    await userEvent.click(screen.getByRole("link", { name: "Volver a cotizaciones" }));

    const dialog = await screen.findByRole("dialog", { name: "¿Salir sin enviar la cotización?" });
    await userEvent.click(within(dialog).getByRole("button", { name: "Seguir escribiendo" }));
    expect(router.state.location.pathname).toBe(`${LIST}/${first.quoteId}`);
    expect(price("Galletas de avena")).toHaveValue("45000");

    await userEvent.click(screen.getByRole("link", { name: "Volver a cotizaciones" }));
    await userEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Salir" }));
    await waitFor(() => expect(router.state.location.pathname).toBe(LIST));
  });

  it("devolver a pendientes la suelta y vuelve a la lista", async () => {
    const desk = taken();
    const { router } = open(`${LIST}/${first.quoteId}`, desk);

    await userEvent.click(await screen.findByRole("button", { name: "Devolver a pendientes" }));

    await waitFor(() => expect(router.state.location.pathname).toBe(LIST));
    expect(await screen.findByText("Devolviste COT-2026-000001 a pendientes.")).toBeInTheDocument();
    expect(desk.state.quotes[0]!.advisorName).toBeNull();
    expect(await screen.findByRole("button", { name: "Tomar COT-2026-000001" })).toBeInTheDocument();
  });

  it("si la tomó otro, no hay formulario: solo quién la tiene", async () => {
    open(`${LIST}/${first.quoteId}`, fakeDesk([requestOf(1, { advisorName: "Pedro", takenAt: "2026-12-15T13:05:00Z" })]));

    expect(await screen.findByText("Tomada por Pedro")).toBeInTheDocument();
    expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Tomar/ })).not.toBeInTheDocument();
  });
});

describe("En vivo en el detalle", () => {
  it("si el cliente la cancela mientras la mira, se ve sin recargar", async () => {
    const desk = fakeDesk([requestOf(1, { advisorName: "Laura", takenAt: "2026-12-15T13:05:00Z" })]);
    open(`${LIST}/${first.quoteId}`, desk);

    await screen.findByRole("textbox", { name: "Precio por caja de Galletas de avena" });
    await waitFor(() => expect(realtime.destinations()).toContain(`/topic/quotes/${first.quoteId}`));
    desk.state.quotes[0]!.status = "cancelled";
    desk.state.versions[first.quoteId] = 2;
    realtime.send(`/topic/quotes/${first.quoteId}`, "quote_status_changed", { quoteId: first.quoteId, version: 2 });

    expect(await screen.findByText("Cancelada")).toBeInTheDocument();
    expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
  });

  // HU-QUO-005 (12-ux-ui/quote-adjust.md, A3)
  it("si el cliente la devuelve al carrito mientras la mira, lo dice sin recargar", async () => {
    const desk = fakeDesk([requestOf(1, { advisorName: "Laura", takenAt: "2026-12-15T13:05:00Z" })]);
    open(`${LIST}/${first.quoteId}`, desk);

    await screen.findByRole("textbox", { name: "Precio por caja de Galletas de avena" });
    await waitFor(() => expect(realtime.destinations()).toContain(`/topic/quotes/${first.quoteId}`));
    desk.state.quotes[0]!.status = "returned_to_cart";
    desk.state.versions[first.quoteId] = 2;
    realtime.send(`/topic/quotes/${first.quoteId}`, "quote_status_changed", { quoteId: first.quoteId, version: 2 });

    expect(await screen.findByText("Devuelta al carrito")).toBeInTheDocument();
    expect(screen.getByText("El cliente la devolvió a su carrito para ajustar las cantidades.")).toBeInTheDocument();
    expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
  });

  it("si la devolvió mientras le ponía precios, al enviar ve que terminó y por qué", async () => {
    const desk = fakeDesk([requestOf(1, { advisorName: "Laura", takenAt: "2026-12-15T13:05:00Z" })]);
    open(`${LIST}/${first.quoteId}`, desk);

    await userEvent.type(await screen.findByRole("textbox", { name: "Precio por caja de Galletas de avena" }), "45000");
    await userEvent.type(price("Jabón de barra"), "38000");
    await userEvent.click(screen.getByRole("button", { name: "Enviar cotización" }));
    desk.state.beforeNext = () => (desk.state.quotes[0]!.status = "returned_to_cart");
    await userEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Enviar cotización" }));

    expect(await screen.findByText("Esta solicitud ya terminó.")).toBeInTheDocument();
    expect(await screen.findByText("El cliente la devolvió a su carrito para ajustar las cantidades.")).toBeInTheDocument();
  });
});
