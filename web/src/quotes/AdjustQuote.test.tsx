import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

import { avena, fakeCart, jabon, quoteOf } from "../test/fakeCart";
import { renderAt, serve } from "../test/fakeServer";

vi.mock("../notifications/useRealtime", () => ({ useRealtime: () => "off" }));

// HU-QUO-005 en la web: ajustar las cantidades devolviendo la cotización al carrito (12-ux-ui/quote-adjust.md)

type Cart = ReturnType<typeof fakeCart>;

const PATH = `/cotizaciones/${quoteOf(124).quoteId}`;
const ADJUST = { name: "Ajustar cantidades" };

function open(path: string, cart: Cart) {
  const calls = serve(async (request) => cart.handler(request));
  return { router: renderAt(path), calls };
}

const returns = (calls: Request[]) => calls.filter((c) => c.url.endsWith("/return-to-cart"));

const priced = () =>
  quoteOf(124, {
    status: "priced",
    advisorName: "Laura",
    pricedAt: "2026-12-16T14:00:00Z",
    subtotalAmount: "128000.00",
    taxAmount: "24320.00",
    taxRate: "19.00",
    totalAmount: "152320.00",
  });

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("Ajustar (HU-QUO-005, A1)", () => {
  it("pide confirmar, empieza en Volver y al ajustar lleva al carrito con sus productos, el anuncio y el foco", async () => {
    const cart = fakeCart({ quotes: [quoteOf(124)] });
    const { router } = open(PATH, cart);

    await userEvent.click(await screen.findByRole("button", ADJUST));
    const dialog = screen.getByRole("dialog", { name: "¿Ajustar las cantidades?" });
    expect(dialog).toHaveTextContent(
      "Esta solicitud se cierra y sus productos vuelven a tu carrito, con las cajas apartadas por 5 minutos. Para seguir, la envías de nuevo.",
    );
    expect(dialog).not.toHaveTextContent("precios");
    await waitFor(() => expect(within(dialog).getByRole("button", { name: "Volver" })).toHaveFocus());

    await userEvent.click(within(dialog).getByRole("button", { name: "Ajustar" }));

    await waitFor(() => expect(router.state.location.pathname).toBe("/carrito"));
    const notice = await screen.findByText("Los productos de COT-2026-000124 volvieron a tu carrito. Cambia las cajas y envíala de nuevo.");
    expect(notice.closest("[role='status']")).not.toBeNull();
    await waitFor(() => expect(screen.getByRole("heading", { name: "Carrito" })).toHaveFocus());
    expect(await screen.findByText("Galletas de avena")).toBeInTheDocument();
    expect(screen.getByText("Jabón de barra")).toBeInTheDocument();
    expect(screen.getByRole("timer")).toBeInTheDocument();
    expect(cart.state.boxes).toEqual({ [avena]: 2, [jabon]: 1 });
    expect(cart.state.quotes[0]!.status).toBe("returned_to_cart");
  });

  it("cotizada, está junto a confirmar y avisa que los precios se pierden", async () => {
    open(PATH, fakeCart({ quotes: [priced()] }));

    expect(await screen.findByRole("button", { name: "Confirmar como pedido" })).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", ADJUST));
    expect(screen.getByRole("dialog")).toHaveTextContent("Los precios de esta cotización se pierden: el asesor la cotiza de nuevo.");
  });

  it("con productos en el carrito no pregunta: dice que lo envíe o lo vacíe, con el enlace al carrito", async () => {
    const cart = fakeCart({ quotes: [quoteOf(124)], boxes: { [avena]: 1 } });
    const { calls } = open(PATH, cart);

    await userEvent.click(await screen.findByRole("button", ADJUST));
    const dialog = screen.getByRole("dialog");
    expect(dialog).toHaveTextContent("Tu carrito tiene productos. Envíalo o vacíalo para ajustar esta cotización.");
    expect(within(dialog).getByRole("link", { name: "Ver mi carrito" })).toHaveAttribute("href", "/carrito");
    expect(within(dialog).queryByRole("button", { name: "Ajustar" })).not.toBeInTheDocument();
    expect(returns(calls)).toHaveLength(0);
  });

  it("si el carrito se llenó en otra pestaña, la API lo frena y lo dice igual", async () => {
    const cart = fakeCart({ quotes: [quoteOf(124)] });
    const { router } = open(PATH, cart);

    await userEvent.click(await screen.findByRole("button", ADJUST));
    cart.state.boxes = { [avena]: 1 };
    await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Ajustar" }));

    expect(await screen.findByText("Tu carrito tiene productos. Envíalo o vacíalo para ajustar esta cotización.")).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(PATH);
    expect(cart.state.quotes[0]!.status).toBe("in_review");
  });

  it("si ya terminó, dice en qué quedó", async () => {
    const cart = fakeCart({ quotes: [quoteOf(124)] });
    open(PATH, cart);

    await userEvent.click(await screen.findByRole("button", ADJUST));
    cart.state.quotes[0]!.status = "ordered";
    await userEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Ajustar" }));

    expect(await screen.findByText("Esta cotización ya no se puede ajustar.")).toBeInTheDocument();
    expect(await screen.findByText("Pedido")).toBeInTheDocument();
    expect(screen.queryByRole("button", ADJUST)).not.toBeInTheDocument();
  });
});

describe("Después de ajustar (A2)", () => {
  it("la devuelta dice cuándo, en texto, y ya no tiene acciones", async () => {
    open(PATH, fakeCart({ quotes: [quoteOf(124, { status: "returned_to_cart", returnedAt: "2026-12-16T15:05:00Z" })] }));

    expect(await screen.findByText("Devuelta al carrito")).toBeInTheDocument();
    expect(screen.getByText(/La devolviste a tu carrito el 16 dic 2026, \d{1,2}:05/)).toBeInTheDocument();
    expect(screen.queryByRole("button", ADJUST)).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Cancelar solicitud" })).not.toBeInTheDocument();
  });
});
