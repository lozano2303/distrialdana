import type { QuotesSchemas } from "@distrialdana/api-client";

import { fakeChat } from "./fakeChat";
import { json } from "./fakeServer";

type Cart = QuotesSchemas["Cart"];
type Item = Cart["items"][number];
type Quote = QuotesSchemas["Quote"];
type Order = QuotesSchemas["Order"];

// Un carrito falso que se porta como la API (07-quotes.yaml): versión con If-Match, cajas que alcanzan o no, y la
// reserva de 5 minutos. Las pruebas cambian lo que haya en la bodega con {@code stock}.

export const centro = { customerId: "0190a000-0000-7000-8000-0000000000c1", agencyId: 1, address: "Calle 1 # 2-3", municipalityName: "Neiva, Huila", canReserve: true };
export const norte = { ...centro, customerId: "0190a000-0000-7000-8000-0000000000c2", address: "Carrera 5 # 6-7" };
export const otraAgencia = { ...centro, customerId: "0190a000-0000-7000-8000-0000000000c3", agencyId: 2, address: "Avenida 8 # 9-10", municipalityName: "Pitalito, Huila" };

export const avena = "0190a000-0000-7000-8000-0000000000a1";
export const jabon = "0190a000-0000-7000-8000-0000000000a3";

const PRODUCTS: Record<string, Omit<Item, "boxes" | "status" | "maxBoxes">> = {
  [avena]: { presentationId: avena, reference: "REF-0001", productSlug: "galletas-de-avena", productName: "Galletas de avena", shortName: "GALL AVENA X12", unitsPerBox: 12, imageUrl: null },
  [jabon]: { presentationId: jabon, reference: "REF-0003", productSlug: "jabon-de-barra", productName: "Jabón de barra", shortName: "JABON BARRA X50", unitsPerBox: 50, imageUrl: null },
};

const registrationBranch = (branch: typeof centro, n: number) => ({
  branchId: n,
  address: branch.address,
  neighborhood: null,
  municipalityId: branch.municipalityName.startsWith("Neiva") ? 1 : 2,
  latitude: null,
  longitude: null,
  customerId: branch.customerId,
  agencyId: branch.agencyId,
  canReserve: branch.canReserve,
});

export const registration = (status = "approved", branches: object[] = [registrationBranch(centro, 1)]) => ({
  registrationId: "0190a000-0000-7000-8000-0000000000d1",
  status,
  businessName: "Tienda de Ejemplo",
  quickReviewRequested: false,
  reviewNote: null,
  branches,
  createdAt: "2026-12-05T15:00:00Z",
});

const coverage = {
  items: [
    { agencyId: 1, name: "Agencia Centro", municipalityName: "Neiva", departmentName: "Huila", isHeadquarters: true, municipalities: [{ municipalityId: 1, name: "Neiva", departmentName: "Huila" }] },
    { agencyId: 2, name: "Agencia Sur", municipalityName: "Pitalito", departmentName: "Huila", isHeadquarters: false, municipalities: [{ municipalityId: 2, name: "Pitalito", departmentName: "Huila" }] },
  ],
};

interface Options {
  /** Las sucursales aprobadas de la cuenta. */
  branches?: (typeof centro)[];
  /** La escogida; sin ella, la única que puede pedir. */
  branch?: typeof centro | null;
  boxes?: Record<string, number>;
  /** Las cajas de cada presentación por agencia, contando las que aparte este carrito. */
  stock?: Record<string, Record<number, number>>;
  /** Cuánto le queda a la reserva, en segundos; 0 = ya venció. */
  secondsLeft?: number;
  /** Cuánto está corrido el reloj del servidor frente al del equipo, en milisegundos. */
  skew?: number;
  registration?: object | null;
  /** Las cotizaciones que ya tiene la cuenta, la más nueva primero. */
  quotes?: Quote[];
  /** Sus pedidos. */
  orders?: Order[];
  submitBlockedBy?: Cart["submitBlockedBy"];
  cancellationsLeftToday?: number;
}

/** Una cotización de la cuenta, como la responde la API. */
export function quoteOf(number: number, overrides: Partial<Quote> = {}): Quote {
  const id = String(number).padStart(12, "0");
  return {
    quoteId: `0190a000-0000-7000-8000-${id}`,
    quoteNumber: `COT-2026-${String(number).padStart(6, "0")}`,
    status: "in_review",
    agencyId: 1,
    branch: { customerId: centro.customerId, address: centro.address, municipalityName: "Neiva" },
    totalBoxes: 3,
    totalAmount: null,
    requestedAt: "2026-12-14T20:20:00Z",
    cancelReason: null,
    cancelledAt: null,
    items: [
      { quoteItemId: number * 10, presentationId: avena, reference: "REF-0001", description: "Galletas de avena", unitsPerBox: 12, boxes: 2, pricePerBox: null, lineTotal: null },
      { quoteItemId: number * 10 + 1, presentationId: jabon, reference: "REF-0003", description: "Jabón de barra", unitsPerBox: 50, boxes: 1, pricePerBox: null, lineTotal: null },
    ],
    ...overrides,
  };
}

/** El pedido de una cotización cotizada, como lo responde la API: contra entrega a la sucursal, de Laura. */
export function orderOf(quote: Quote, overrides: Partial<Order> = {}): Order {
  const number = quote.quoteNumber.slice(-6);
  return {
    orderId: `0190b000-0000-7000-8000-000000${number}`,
    orderNumber: `PED-2026-${number}`,
    quoteId: quote.quoteId,
    quoteNumber: quote.quoteNumber,
    status: "confirmed",
    customerName: "Tienda de Ejemplo",
    branch: quote.branch,
    advisorName: quote.advisorName ?? "Laura",
    paymentMethod: "cash_on_delivery",
    payment: { state: "on_delivery", lastAttemptStatus: null, paidAt: null },
    deliveryType: "registered_address",
    deliveryAddress: null,
    deliveryMunicipalityName: null,
    deliveryNote: null,
    deliveryConfirmed: true,
    deliveryConfirmedAt: null,
    subtotalAmount: quote.subtotalAmount ?? "0.00",
    taxAmount: quote.taxAmount ?? "0.00",
    taxRate: quote.taxRate ?? "19.00",
    totalAmount: quote.totalAmount ?? "0.00",
    items: quote.items.map((item) => ({ ...item, pricePerBox: item.pricePerBox ?? "0.00", lineTotal: item.lineTotal ?? "0.00" })),
    rejectionReason: null,
    history: [{ status: "confirmed", note: null, createdAt: "2026-12-16T14:10:00Z" }],
    createdAt: "2026-12-16T14:10:00Z",
    ...overrides,
  };
}

export function fakeCart(options: Options = {}) {
  const branches = options.branches ?? [centro];
  const open = branches.filter((b) => b.canReserve);
  const state = {
    version: 0,
    branch: options.branch === undefined ? (open.length === 1 ? open[0]! : null) : options.branch,
    boxes: { ...options.boxes } as Record<string, number>,
    stock: options.stock ?? { [avena]: { 1: 18, 2: 1 }, [jabon]: { 1: 5, 2: 0 } },
    /** Lo apartado, en la hora del equipo. */
    expiresAt: Object.keys(options.boxes ?? {}).length ? Date.now() + (options.secondsLeft ?? 300) * 1000 : 0,
    /** Los que no estaban apartados cuando volvió a haber cajas. */
    returned: [] as string[],
    /** Para que el siguiente cambio llegue después de uno de otra pestaña. */
    beforeNextChange: undefined as (() => void) | undefined,
    quotes: [...(options.quotes ?? [])],
    orders: [...(options.orders ?? [])],
    /** Lo que mandó al confirmar, y los pagos que abrió en la pasarela. */
    confirmed: [] as unknown[],
    payments: [] as string[],
    submitBlockedBy: options.submitBlockedBy ?? null,
    cancellationsLeftToday: options.cancellationsLeftToday ?? 3,
    /** "after": el envío llega, pero la respuesta se pierde. "before": no alcanza a llegar. */
    dropSubmit: null as "after" | "before" | null,
    /** El chat de las cotizaciones, del lado del cliente. */
    chat: fakeChat("customer"),
    registration: options.registration === undefined ? registration("approved", branches.map((b, i) => registrationBranch(b, i + 1))) : options.registration,
  };
  const skew = options.skew ?? 0;
  const held = () => state.expiresAt > Date.now();
  const stockOf = (id: string) => (state.branch ? (state.stock[id]?.[state.branch.agencyId] ?? 0) : 0);

  const view = (adjustments: Cart["adjustments"] = []) => {
    const items = Object.entries(state.boxes).map(([id, boxes]): Item => {
      const available = stockOf(id);
      const status = available === 0 ? "sold_out" : held() && !state.returned.includes(id) ? "reserved" : "not_reserved";
      return { ...PRODUCTS[id]!, boxes, status, maxBoxes: Math.min(50, available) };
    });
    const body: Cart = {
      branch: state.branch,
      items,
      totalBoxes: items.filter((i) => i.status !== "sold_out").reduce((sum, i) => sum + i.boxes, 0),
      reservationExpiresAt: items.some((i) => i.status === "reserved") ? new Date(state.expiresAt + skew).toISOString() : null,
      serverTime: new Date(Date.now() + skew).toISOString(),
      adjustments,
      submitBlockedBy: state.submitBlockedBy,
      cancellationsLeftToday: state.cancellationsLeftToday,
    };
    return json(200, body, { ETag: `"${state.version}"` });
  };
  const problem = (status: number, code: string, detail: string, extra: object = {}) => json(status, { status, code, title: detail, detail, ...extra });

  /** Deja cada producto en lo que alcance y lo cuenta. */
  const reserve = () => {
    const adjustments: Cart["adjustments"] = [];
    state.returned = [];
    for (const [id, wanted] of Object.entries(state.boxes)) {
      const available = stockOf(id);
      if (available >= wanted) continue;
      adjustments.push({ presentationId: id, productName: PRODUCTS[id]!.productName, previousBoxes: wanted, boxes: available });
      if (available > 0) state.boxes[id] = available;
    }
    state.expiresAt = Date.now() + 300_000;
    return adjustments;
  };

  const handler = async (request: Request): Promise<Response | undefined> => {
    const { pathname } = new URL(request.url);
    if (pathname === "/api/v1/locations/coverage") return json(200, coverage);
    if (pathname === "/api/v1/customers/me/business-registration") {
      return state.registration ? json(200, state.registration) : json(404, { status: 404, code: "not_found", title: "No está" });
    }
    if (pathname.startsWith("/api/v1/quotes/quotes")) return quotes(request, pathname);
    if (pathname.startsWith("/api/v1/quotes/orders")) return orders(pathname);
    if (!pathname.startsWith("/api/v1/quotes/carts/me")) return undefined;
    if (request.method === "GET") return view();

    state.beforeNextChange?.();
    state.beforeNextChange = undefined;
    if (request.headers.get("If-Match") !== `"${state.version}"`) return problem(412, "precondition_failed", "Tu carrito cambió");
    if (pathname.endsWith("/submit")) return submit();
    const id = pathname.split("/items/")[1];
    let adjustments: Cart["adjustments"] = [];
    if (pathname.endsWith("/branch")) {
      const { customerId } = (await request.json()) as { customerId: string };
      state.branch = branches.find((b) => b.customerId === customerId)!;
      adjustments = reserve();
    } else if (request.method === "DELETE") {
      if (id) delete state.boxes[id];
      else state.boxes = {};
      state.expiresAt = Date.now() + 300_000;
    } else if (pathname.endsWith("/reserve")) {
      adjustments = reserve();
    } else {
      const { boxes } = (await request.json()) as { boxes: number };
      if (!state.branch) return problem(409, "branch_required", "Escoge una sucursal");
      if (boxes > 50) return problem(422, "box_limit_exceeded", "Puedes pedir hasta 50 cajas de este producto. Si necesitas más, escríbele a tu asesor.", { maxBoxes: 50 });
      if (boxes > stockOf(id!)) return problem(409, "stock_not_available", "No alcanzan las cajas", { availableBoxes: stockOf(id!) });
      state.boxes[id!] = boxes;
      state.expiresAt = Date.now() + 300_000;
    }
    state.version++;
    return view(adjustments);
  };
  /** Todo lo del carrito con todas sus cajas, o no se envía nada (12-ux-ui/quote-request.md, S1). */
  function submit() {
    if (state.dropSubmit === "before") throw new TypeError("Failed to fetch");
    if (Object.keys(state.boxes).length === 0) return problem(409, "cart_empty", "Tu carrito está vacío");
    if (state.submitBlockedBy === "open_quotes_limit") return problem(409, "open_quotes_limit", "Puedes tener hasta 2 abiertas.");
    if (state.submitBlockedBy === "daily_cancellations_limit") return problem(409, "daily_cancellations_limit", "Mañana puedes enviar otra solicitud.");
    if (Object.entries(state.boxes).some(([id, boxes]) => boxes > stockOf(id))) return problem(409, "cart_not_available", "Revisa tu carrito y vuelve a enviarlo.");
    const quote = quoteOf(state.quotes.length + 1, {
      branch: { customerId: state.branch!.customerId, address: state.branch!.address, municipalityName: state.branch!.municipalityName.split(",")[0]! },
      totalBoxes: Object.values(state.boxes).reduce((sum, boxes) => sum + boxes, 0),
      items: Object.entries(state.boxes).map(([id, boxes], n) => ({
        quoteItemId: n + 1, presentationId: id, reference: PRODUCTS[id]!.reference, description: PRODUCTS[id]!.productName,
        unitsPerBox: PRODUCTS[id]!.unitsPerBox, boxes, pricePerBox: null, lineTotal: null,
      })),
    });
    state.quotes.unshift(quote);
    state.boxes = {};
    state.version++;
    if (state.dropSubmit === "after") throw new TypeError("Failed to fetch");
    return json(201, quote, { Location: `/api/v1/quotes/quotes/${quote.quoteId}` });
  }

  async function quotes(request: Request, pathname: string) {
    const [quoteId, action] = pathname.replace("/api/v1/quotes/quotes", "").split("/").filter(Boolean);
    if (!quoteId) {
      const url = new URL(request.url);
      const page = Number(url.searchParams.get("page") ?? 0);
      const size = Number(url.searchParams.get("size") ?? 20);
      const items = state.quotes.slice(page * size, (page + 1) * size).map(({ quoteId, quoteNumber, status, branch, totalBoxes, totalAmount, orderId, orderNumber, requestedAt }) => ({ quoteId, quoteNumber, status, branch, totalBoxes, totalAmount, orderId, orderNumber, requestedAt }));
      return json(200, { items, page: { number: page, size, totalElements: state.quotes.length, totalPages: Math.ceil(state.quotes.length / size) } });
    }
    const quote = state.quotes.find((q) => q.quoteId === quoteId);
    if (!quote) return problem(404, "quote_not_found", "No existe o no es de tu cuenta.");
    if (action === "messages") return state.chat.handle(request, quote);
    if (action === "confirm") return confirm(quote, (await request.json()) as Record<string, unknown>);
    if (action === "return-to-cart") return returnToCart(quote);
    if (action === "cancel") {
      if (quote.status !== "in_review" && quote.status !== "priced") return problem(409, "quote_closed", "Esta cotización ya no se puede cancelar.", { quoteStatus: quote.status });
      quote.status = "cancelled";
      quote.cancelReason = "customer_request";
      quote.cancelledAt = new Date().toISOString();
      state.cancellationsLeftToday = Math.max(0, state.cancellationsLeftToday - 1);
      if (state.cancellationsLeftToday === 0) state.submitBlockedBy = "daily_cancellations_limit";
    }
    return json(200, quote, { ETag: '"1"' });
  }

  /** Como la API: solo abierta y con el carrito vacío; sus cajas pasan apartadas al carrito, con 5 minutos nuevos. */
  function returnToCart(quote: Quote) {
    if (quote.status !== "in_review" && quote.status !== "priced") return problem(409, "quote_closed", "Esta cotización ya no se puede ajustar.", { quoteStatus: quote.status });
    if (Object.keys(state.boxes).length > 0) return problem(409, "cart_not_empty", "Envíalo o vacíalo para ajustar esta cotización.");
    quote.status = "returned_to_cart";
    quote.returnedAt = new Date().toISOString();
    state.branch = branches.find((b) => b.customerId === quote.branch.customerId) ?? state.branch;
    state.boxes = Object.fromEntries(quote.items.map((item) => [item.presentationId, item.boxes]));
    state.expiresAt = Date.now() + 300_000;
    state.returned = [];
    state.version += 1;
    return view();
  }

  /** Como la API: solo una cotizada, y el pedido copia sus montos. */
  function confirm(quote: Quote, body: Record<string, unknown>) {
    state.confirmed.push(body);
    if (quote.status !== "priced") {
      const existing = state.orders.find((o) => o.quoteId === quote.quoteId);
      return problem(409, "quote_not_priced", "Solo se confirma una cotización con precios.", { quoteStatus: quote.status, ...(existing ? { orderId: existing.orderId } : {}) });
    }
    const other = body.deliveryType === "other_address";
    const transfer = body.paymentMethod === "bank_transfer";
    const order = orderOf(quote, {
      paymentMethod: transfer ? "bank_transfer" : "cash_on_delivery",
      payment: { state: transfer ? "awaiting" : "on_delivery", lastAttemptStatus: null, paidAt: null },
      deliveryType: other ? "other_address" : "registered_address",
      deliveryAddress: other ? (body.deliveryAddress as string) : null,
      deliveryMunicipalityName: other ? "Neiva, Huila" : null,
      deliveryNote: other ? ((body.deliveryNote as string | undefined) ?? null) : null,
      deliveryConfirmed: !other,
    });
    state.orders.push(order);
    quote.status = "ordered";
    quote.orderId = order.orderId;
    quote.orderNumber = order.orderNumber;
    return json(201, order, { Location: `/api/v1/quotes/orders/${order.orderId}`, ETag: '"0"' });
  }

  function orders(pathname: string) {
    const [orderId, action] = pathname.replace("/api/v1/quotes/orders", "").split("/").filter(Boolean);
    const order = state.orders.find((o) => o.orderId === orderId);
    if (!order) return problem(404, "order_not_found", "No existe o no es de tu cuenta.");
    if (action === "payments") {
      if (order.paymentMethod !== "bank_transfer") return problem(409, "not_an_online_payment", "Se paga cuando lo recibes.");
      if (order.payment.state === "paid") return problem(409, "order_already_paid", "Recibimos tu pago.");
      const paymentId = `fake_${state.payments.length + 1}`;
      state.payments.push(paymentId);
      order.payment = { state: "awaiting", lastAttemptStatus: "pending", paidAt: null };
      return json(201, { paymentId, redirectUrl: `http://localhost:4001/pay.html?id=${paymentId}` });
    }
    return json(200, order, { ETag: '"0"' });
  }

  return { state, handler };
}
