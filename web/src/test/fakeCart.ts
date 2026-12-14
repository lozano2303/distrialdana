import type { QuotesSchemas } from "@distrialdana/api-client";

import { json } from "./fakeServer";

type Cart = QuotesSchemas["Cart"];
type Item = Cart["items"][number];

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
      submitBlockedBy: null,
      cancellationsLeftToday: 3,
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
    if (!pathname.startsWith("/api/v1/quotes/carts/me")) return undefined;
    if (request.method === "GET") return view();

    state.beforeNextChange?.();
    state.beforeNextChange = undefined;
    if (request.headers.get("If-Match") !== `"${state.version}"`) return problem(412, "precondition_failed", "Tu carrito cambió");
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
  return { state, handler };
}
