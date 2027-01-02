import type { QuotesSchemas } from "@distrialdana/api-client";

import { fakeChat } from "./fakeChat";
import { json } from "./fakeServer";

type Quote = QuotesSchemas["Quote"];
type Order = QuotesSchemas["Order"];

// Las cotizaciones del lado del asesor, como las responde la API (07-quotes.yaml, HU-QUO-003): pendientes, mías,
// tomar, devolver y poner precios con If-Match. Todos los datos son ficticios.

/** Quien usa el panel en estas pruebas se llama así. */
export const ME = "Laura";

const problem = (status: number, code: string, detail: string, extra: object = {}) =>
  json(status, { type: "about:blank", title: code, status, code, detail, ...extra });

/** Una solicitud de la agencia 1, sin tomar: 2 cajas de avena y 1 de jabón. */
export function requestOf(number: number, overrides: Partial<Quote> = {}): Quote {
  const id = String(number).padStart(12, "0");
  return {
    quoteId: `0190a000-0000-7000-8000-${id}`,
    quoteNumber: `COT-2026-${String(number).padStart(6, "0")}`,
    status: "in_review",
    branch: { customerId: "0190a000-0000-7000-8000-00000000c001", address: "Calle 1 # 2-3", municipalityName: "Neiva" },
    totalBoxes: 3,
    totalItems: 2,
    agencyId: 1,
    customerName: "Tienda de Ejemplo",
    totalAmount: null,
    subtotalAmount: null,
    taxAmount: null,
    taxRate: "19.00",
    requestedAt: new Date(Date.UTC(2026, 11, 15, 13, number)).toISOString(),
    advisorName: null,
    takenAt: null,
    pricedAt: null,
    cancelReason: null,
    cancelledAt: null,
    items: [
      { quoteItemId: number * 10, presentationId: "0190a000-0000-7000-8000-0000000000a1", reference: "REF-0001", description: "Galletas de avena", unitsPerBox: 12, boxes: 2, pricePerBox: null, lineTotal: null },
      { quoteItemId: number * 10 + 1, presentationId: "0190a000-0000-7000-8000-0000000000a3", reference: "REF-0003", description: "Jabón de barra", unitsPerBox: 50, boxes: 1, pricePerBox: null, lineTotal: null },
    ],
    ...overrides,
  };
}

const money = (value: number) => value.toFixed(2);

/** @param orders los pedidos de las cotizaciones que ya son pedido */
export function fakeDesk(quotes: Quote[], orders: Order[] = []) {
  const state = {
    quotes: quotes.map((quote) => ({ ...quote })),
    orders: orders.map((order) => ({ ...order })),
    /** Las direcciones que confirmó el asesor. */
    confirmedAddresses: [] as string[],
    versions: {} as Record<string, number>,
    /** Lo que mandó la web al poner precios. */
    priced: [] as { ifMatch: string | null; body: unknown }[],
    /** El chat de las cotizaciones, del lado del asesor. */
    chat: fakeChat("advisor"),
    /** Lo que mandó la web al cancelar. */
    cancelled: [] as unknown[],
    /** La respuesta de la siguiente cancelación, para simular una falla. */
    nextCancel: undefined as Response | undefined,
    /** Para que otro asesor la tome o el cliente la cancele justo antes. */
    beforeNext: undefined as (() => void) | undefined,
  };
  const version = (quoteId: string) => state.versions[quoteId] ?? 1;
  const bump = (quoteId: string) => (state.versions[quoteId] = version(quoteId) + 1);
  const summary = (q: Quote) => {
    const { quoteId, quoteNumber, status, branch, totalBoxes, totalItems, agencyId, customerName, totalAmount, requestedAt, reviewExpiresAt, offerExpiresAt } = q;
    return {
      quoteId,
      quoteNumber,
      status,
      branch,
      totalBoxes,
      totalItems,
      agencyId,
      customerName,
      totalAmount,
      requestedAt,
      reviewExpiresAt: reviewExpiresAt ?? null,
      offerExpiresAt: offerExpiresAt ?? null,
    };
  };
  const page = (items: Quote[]) => json(200, { items: items.map(summary), page: { number: 0, size: 20, totalElements: items.length, totalPages: 1 } });
  const one = (quote: Quote) => json(200, quote, { ETag: `"${version(quote.quoteId)}"` });
  const closed = (quote: Quote) =>
    quote.status !== "in_review" && quote.status !== "priced"
      ? problem(409, "quote_closed", "El cliente la canceló o ya terminó.", { quoteStatus: quote.status })
      : quote.status === "priced"
        ? problem(409, "quote_not_in_review", "Ya tiene precios.", { quoteStatus: quote.status })
        : null;

  async function handler(request: Request): Promise<Response | undefined> {
    const url = new URL(request.url);
    if (url.pathname.startsWith("/api/v1/quotes/orders")) return order(request, url.pathname);
    if (!url.pathname.startsWith("/api/v1/quotes/quotes")) return undefined;
    const [quoteId, action] = url.pathname.replace("/api/v1/quotes/quotes", "").split("/").filter(Boolean);
    if (request.method === "POST") {
      const next = state.beforeNext;
      state.beforeNext = undefined;
      next?.();
    }
    if (!quoteId) {
      const view = url.searchParams.get("view");
      if (view === "pending") {
        return page(state.quotes.filter((q) => q.status === "in_review" && !q.advisorName).sort((a, b) => a.requestedAt.localeCompare(b.requestedAt)));
      }
      if (view === "mine") return page(state.quotes.filter((q) => q.advisorName === ME));
      return problem(400, "view_required", "Envía view=pending o view=mine.");
    }
    const quote = state.quotes.find((q) => q.quoteId === quoteId);
    if (!quote) return problem(404, "quote_not_found", "No existe o es de otra agencia.");
    if (!action) return one(quote);
    if (action === "messages") return state.chat.handle(request, quote);
    if (action === "take") {
      const ended = closed(quote);
      if (ended) return ended;
      if (quote.advisorName && quote.advisorName !== ME) {
        return problem(409, "quote_already_taken", "Otro asesor tomó esta solicitud primero.", { advisorName: quote.advisorName, quoteStatus: quote.status });
      }
      if (!quote.advisorName) {
        quote.advisorName = ME;
        quote.takenAt = new Date().toISOString();
        bump(quoteId);
      }
      return one(quote);
    }
    if (action === "release") {
      const ended = closed(quote);
      if (ended) return ended;
      quote.advisorName = null;
      quote.takenAt = null;
      bump(quoteId);
      return one(quote);
    }
    if (action === "cancel") {
      const body = (await request.json()) as { reason: "customer_inactive" | "possible_false_order" };
      state.cancelled.push(body);
      const next = state.nextCancel;
      state.nextCancel = undefined;
      if (next) return next;
      if (quote.status !== "priced") {
        const ended = closed(quote);
        if (ended) return ended;
      }
      const last = state.chat.state.messages.filter((m) => m.senderType !== "system").at(-1);
      if (last?.senderType !== "advisor") return problem(409, "customer_not_asked", "Escríbele al cliente por el chat.");
      Object.assign(quote, { status: "cancelled", cancelReason: body.reason, cancelledAt: new Date().toISOString() });
      bump(quoteId);
      return one(quote);
    }
    if (action === "price") {
      const ifMatch = request.headers.get("If-Match");
      const body = (await request.json()) as { items: { quoteItemId: number; pricePerBox: string }[] };
      state.priced.push({ ifMatch, body });
      const ended = closed(quote);
      if (ended) return ended;
      if (ifMatch !== `"${version(quoteId)}"`) return problem(412, "precondition_failed", "Cambió mientras escribías.");
      let subtotal = 0;
      for (const item of quote.items) {
        const price = Number(body.items.find((line) => line.quoteItemId === item.quoteItemId)?.pricePerBox);
        item.pricePerBox = money(price);
        item.lineTotal = money(price * item.boxes);
        subtotal += price * item.boxes;
      }
      const tax = Math.round((subtotal * 19) / 100);
      Object.assign(quote, {
        status: "priced",
        subtotalAmount: money(subtotal),
        taxAmount: money(tax),
        totalAmount: money(subtotal + tax),
        taxRate: "19.00",
        pricedAt: new Date().toISOString(),
      });
      bump(quoteId);
      return one(quote);
    }
    return undefined;
  }

  /** El pedido, y confirmar su otra dirección: solo el asesor que la cotizó. */
  function order(request: Request, pathname: string) {
    const [orderId, ...action] = pathname.replace("/api/v1/quotes/orders", "").split("/").filter(Boolean);
    const found = state.orders.find((o) => o.orderId === orderId);
    if (!found) return problem(404, "order_not_found", "No existe.");
    if (request.method === "POST" && action.join("/") === "delivery-address/confirm") {
      if (found.advisorName !== ME) return problem(403, "forbidden", "Solo la confirma el asesor que cotizó la cotización.");
      if (found.deliveryType !== "other_address") return problem(409, "not_other_address", "El pedido va a la dirección registrada.");
      state.confirmedAddresses.push(found.orderId);
      found.deliveryConfirmed = true;
      found.deliveryConfirmedAt ??= "2026-12-16T15:00:00Z";
    }
    return json(200, found, { ETag: '"1"' });
  }

  return { state, handler };
}
