import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

import { avena, fakeCart, jabon, quoteOf } from "../test/fakeCart";
import { renderAt, serve } from "../test/fakeServer";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

// HU-QUO-002, HU-QUO-006 y HU-QUO-007 en la web (12-ux-ui/quote-request.md)

type Cart = ReturnType<typeof fakeCart>;

function open(path: string, cart: Cart) {
  const calls = serve(async (request) => cart.handler(request));
  return { router: renderAt(path), calls };
}

const submits = (calls: Request[]) => calls.filter((c) => c.url.endsWith("/carts/me/submit"));
const SEND = { name: "Solicitar cotización" };

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("Enviar el carrito (HU-QUO-002, S1)", () => {
  it("crea la cotización, deja el carrito vacío y lleva al detalle con el número", async () => {
    const cart = fakeCart({ boxes: { [avena]: 2, [jabon]: 1 } });
    const { router } = open("/carrito", cart);

    expect(await screen.findByText("Tu asesor te responde con los precios. Todavía no es un pedido.")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", SEND));

    const received = await screen.findByText(/Recibimos tu solicitud COT-2026-000001/);
    expect(received).toHaveTextContent("Tu asesor te responde en horario hábil");
    expect(router.state.location.pathname).toBe(`/cotizaciones/${cart.state.quotes[0]!.quoteId}`);
    // El foco pasa al mensaje de recibido
    await waitFor(() => expect(received.closest("[tabindex]")).toHaveFocus());
    expect(screen.getAllByText("Esperando al asesor").length).toBeGreaterThan(0);
    expect(screen.getByText("Galletas de avena")).toBeInTheDocument();
    expect(screen.getByText(/Enviada el \d{1,2} [a-z]{3} \d{4}, \d{1,2}:\d{2}/)).toBeInTheDocument();
    expect(cart.state.boxes).toEqual({});
    // El contador de la reserva ya no está: en revisión no vencen
    expect(screen.queryByRole("timer")).not.toBeInTheDocument();
  });

  it("si ya no alcanzan las cajas no envía nada, vuelve a reservar lo que haya y dice que revise", async () => {
    const cart = fakeCart({ boxes: { [avena]: 5 }, secondsLeft: 0 });
    const { router, calls } = open("/carrito", cart);

    await screen.findByRole("button", SEND);
    cart.state.stock[avena] = { 1: 3 };
    await userEvent.click(screen.getByRole("button", SEND));

    expect(await screen.findByText("Algunas cajas ya no están. Revisa tu carrito y vuelve a enviarlo.")).toBeInTheDocument();
    expect(cart.state.quotes).toHaveLength(0);
    await waitFor(() => expect(calls.some((c) => c.url.endsWith("/carts/me/reserve"))).toBe(true));
    expect(await screen.findByText(/Ajustamos tu carrito a 3/)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe("/carrito");
  });

  it("con un producto sin cajas el botón no deja enviar y dice por qué", async () => {
    const cart = fakeCart({ boxes: { [avena]: 2, [jabon]: 1 }, stock: { [avena]: { 1: 18 }, [jabon]: { 1: 0 } } });
    const { calls } = open("/carrito", cart);

    const button = await screen.findByRole("button", SEND);
    expect(button).toHaveAttribute("aria-disabled", "true");
    expect(button).toHaveAccessibleDescription("Quita los productos sin cajas para enviar tu solicitud.");
    await userEvent.click(button);
    expect(submits(calls)).toHaveLength(0);
  });

  it("con 2 abiertas no deja enviar y lleva a Mis cotizaciones", async () => {
    const cart = fakeCart({ boxes: { [avena]: 2 }, submitBlockedBy: "open_quotes_limit" });
    const { calls } = open("/carrito", cart);

    const button = await screen.findByRole("button", SEND);
    expect(button).toHaveAttribute("aria-disabled", "true");
    expect(button).toHaveAccessibleDescription(/Ya tienes 2 cotizaciones abiertas. Cuando una termine, puedes enviar otra./);
    expect(screen.getByRole("link", { name: "Ver mis cotizaciones" })).toHaveAttribute("href", "/cotizaciones");
    await userEvent.click(button);
    expect(submits(calls)).toHaveLength(0);
  });

  it("después del límite de cancelaciones dice que mañana puede enviar otra", async () => {
    open("/carrito", fakeCart({ boxes: { [avena]: 2 }, submitBlockedBy: "daily_cancellations_limit" }));

    const button = await screen.findByRole("button", SEND);
    expect(button).toHaveAttribute("aria-disabled", "true");
    expect(button).toHaveAccessibleDescription("Hoy llegaste al límite de cancelaciones. Mañana puedes enviar otra solicitud. Si es urgente, escríbele a tu asesor.");
  });

  it("si otra pestaña cambió el carrito, no envía: lo recarga y lo dice", async () => {
    const cart = fakeCart({ boxes: { [avena]: 2 } });
    open("/carrito", cart);

    await screen.findByRole("button", SEND);
    cart.state.beforeNextChange = () => {
      cart.state.boxes[avena] = 4;
      cart.state.version++;
    };
    await userEvent.click(screen.getByRole("button", SEND));

    expect(await screen.findByText("Tu carrito cambió en otra pestaña. Revísalo y vuelve a enviarlo.")).toBeInTheDocument();
    expect(cart.state.quotes).toHaveLength(0);
    expect(await screen.findByRole("spinbutton", { name: "Cajas de Galletas de avena" })).toHaveValue(4);
  });

  it("si se cae la conexión y sí llegó, lleva a Mis cotizaciones: nunca quedan dos", async () => {
    const cart = fakeCart({ boxes: { [avena]: 2 } });
    const { router } = open("/carrito", cart);

    await screen.findByRole("button", SEND);
    cart.state.dropSubmit = "after";
    await userEvent.click(screen.getByRole("button", SEND));

    await waitFor(() => expect(router.state.location.pathname).toBe("/cotizaciones"));
    expect(await screen.findByText("COT-2026-000001")).toBeInTheDocument();
    expect(cart.state.quotes).toHaveLength(1);
  });

  it("si se cae la conexión y no llegó, lo deja enviar otra vez", async () => {
    const cart = fakeCart({ boxes: { [avena]: 2 } });
    const { router } = open("/carrito", cart);

    await screen.findByRole("button", SEND);
    cart.state.dropSubmit = "before";
    await userEvent.click(screen.getByRole("button", SEND));

    expect(await screen.findByText(/No pudimos enviar tu solicitud/)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe("/carrito");
    cart.state.dropSubmit = null;
    await userEvent.click(screen.getByRole("button", SEND));
    await waitFor(() => expect(router.state.location.pathname).toMatch(/^\/cotizaciones\//));
    expect(cart.state.quotes).toHaveLength(1);
  });

  it("el carrito vacío y el encabezado llevan a Mis cotizaciones", async () => {
    open("/carrito", fakeCart());

    expect(await screen.findByText(/Tu carrito está vacío/)).toBeInTheDocument();
    expect(within(screen.getByRole("main")).getByRole("link", { name: "Mis cotizaciones" })).toHaveAttribute("href", "/cotizaciones");
    expect(within(screen.getByRole("navigation", { name: "Principal" })).getByRole("link", { name: "Mis cotizaciones" })).toHaveAttribute("href", "/cotizaciones");
    expect(screen.queryByRole("button", SEND)).not.toBeInTheDocument();
  });
});

describe("Mis cotizaciones (HU-QUO-007, S2)", () => {
  it("lista la más nueva primero, con fecha, estado y sucursal", async () => {
    open(
      "/cotizaciones",
      fakeCart({
        quotes: [
          quoteOf(124),
          quoteOf(119, { status: "cancelled", totalBoxes: 8, requestedAt: "2026-12-12T15:00:00Z", branch: { customerId: "x", address: "Carrera 4 # 5-6", municipalityName: "Neiva" } }),
        ],
      }),
    );

    const rows = within(await screen.findByRole("list", { name: "Tus cotizaciones" })).getAllByRole("listitem");
    expect(rows).toHaveLength(2);
    expect(rows[0]).toHaveTextContent("COT-2026-000124");
    expect(rows[0]).toHaveTextContent("14 dic 2026");
    expect(rows[0]).toHaveTextContent("Esperando al asesor");
    expect(rows[0]).toHaveTextContent("3 cajas · Calle 1 # 2-3 · Neiva");
    expect(rows[1]).toHaveTextContent("Cancelada");
    expect(rows[1]).toHaveTextContent("8 cajas · Carrera 4 # 5-6 · Neiva");
    expect(within(rows[0]!).getByRole("link", { name: /COT-2026-000124/ })).toHaveAttribute("href", `/cotizaciones/${quoteOf(124).quoteId}`);
  });

  it("sin ninguna, invita a armar el carrito", async () => {
    open("/cotizaciones", fakeCart());

    expect(await screen.findByText(/Todavía no has pedido cotizaciones. Arma tu carrito y envíalo/)).toBeInTheDocument();
    expect(within(screen.getByRole("main")).getByRole("link", { name: /catálogo/ })).toHaveAttribute("href", "/catalogo");
  });

  it("va de a 20", async () => {
    open("/cotizaciones", fakeCart({ quotes: Array.from({ length: 21 }, (_, n) => quoteOf(100 - n)) }));

    expect(within(await screen.findByRole("list", { name: "Tus cotizaciones" })).getAllByRole("listitem")).toHaveLength(20);
    await userEvent.click(screen.getByRole("link", { name: "Siguientes" }));
    expect(await screen.findByText("COT-2026-000080")).toBeInTheDocument();
    expect(within(screen.getByRole("list", { name: "Tus cotizaciones" })).getAllByRole("listitem")).toHaveLength(1);
  });

  it("una que no existe o es de otro se ve igual", async () => {
    open("/cotizaciones/0190a000-0000-7000-8000-00000000ffff", fakeCart());

    expect(await screen.findByText("No encontramos esa cotización")).toBeInTheDocument();
  });
});

describe("Cancelar (HU-QUO-006, S3)", () => {
  const PATH = `/cotizaciones/${quoteOf(124).quoteId}`;

  it("pide confirmar, empieza en Volver, manda el motivo y queda cancelada", async () => {
    const cart = fakeCart({ quotes: [quoteOf(124)] });
    const { calls } = open(PATH, cart);

    await userEvent.click(await screen.findByRole("button", { name: "Cancelar solicitud" }));
    const dialog = screen.getByRole("dialog", { name: "¿Cancelar la solicitud COT-2026-000124?" });
    expect(dialog).toHaveTextContent("Vamos a liberar tus 3 cajas y otros clientes podrán pedirlas. No se puede deshacer.");
    await waitFor(() => expect(within(dialog).getByRole("button", { name: "Volver" })).toHaveFocus());
    expect(dialog).not.toHaveTextContent("mañana");

    await userEvent.click(within(dialog).getByRole("radio", { name: "Ya no lo necesito" }));
    await userEvent.click(within(dialog).getByRole("button", { name: "Cancelar solicitud" }));

    const status = await screen.findByText("Cancelada");
    await waitFor(() => expect(status).toHaveFocus());
    expect(screen.queryByRole("button", { name: "Cancelar solicitud" })).not.toBeInTheDocument();
    const cancel = calls.find((c) => c.url.endsWith("/cancel"))!;
    expect(await cancel.json()).toEqual({ motive: "not_needed" });
  });

  // Escape lo maneja el <dialog> del navegador y jsdom no lo dispara: se revisa en el navegador
  it("sin motivo también se puede, y Volver cierra sin cancelar", async () => {
    const cart = fakeCart({ quotes: [quoteOf(124)] });
    const { calls } = open(PATH, cart);

    await userEvent.click(await screen.findByRole("button", { name: "Cancelar solicitud" }));
    await waitFor(() => expect(within(screen.getByRole("dialog")).getByRole("button", { name: "Volver" })).toHaveFocus());
    await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Volver" }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(calls.some((c) => c.url.endsWith("/cancel"))).toBe(false);

    await userEvent.click(screen.getByRole("button", { name: "Cancelar solicitud" }));
    await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Cancelar solicitud" }));
    expect(await screen.findByText("Cancelada")).toBeInTheDocument();
    expect(await calls.find((c) => c.url.endsWith("/cancel"))!.text()).toBe("{}");
  });

  it("en la que completa el límite del día, avisa antes", async () => {
    open(PATH, fakeCart({ quotes: [quoteOf(124)], cancellationsLeftToday: 1 }));

    await userEvent.click(await screen.findByRole("button", { name: "Cancelar solicitud" }));
    expect(screen.getByRole("dialog")).toHaveTextContent("Es tu última cancelación de hoy. Podrás enviar otra solicitud mañana.");
  });

  it("si ya terminó, dice en qué quedó", async () => {
    const cart = fakeCart({ quotes: [quoteOf(124)] });
    open(PATH, cart);

    await userEvent.click(await screen.findByRole("button", { name: "Cancelar solicitud" }));
    cart.state.quotes[0]!.status = "ordered";
    await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Cancelar solicitud" }));

    expect(await screen.findByText("Esta cotización ya no se puede cancelar.")).toBeInTheDocument();
    expect(await screen.findByText("Pedido")).toBeInTheDocument();
  });
});
