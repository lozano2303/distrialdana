import type { Problem, QuotesSchemas } from "@distrialdana/api-client";
import { queryOptions } from "@tanstack/react-query";

import { api, problemOf } from "../api/api";
import type { MyRegistration } from "../customers/queries";

export type Cart = QuotesSchemas["Cart"];
export type CartItem = Cart["items"][number];
export type Adjustment = Cart["adjustments"][number];
export type CartProblem = Problem & { availableBoxes?: number; maxBoxes?: number };

/** El carrito como llegó, con su versión para el If-Match y el vencimiento en la hora de este equipo. */
export interface CartState {
  cart: Cart;
  etag: string;
  receivedAt: number;
  /** Null si no hay cajas apartadas. */
  expiresAt: number | null;
}

/**
 * Cuánto falta sale de la hora del servidor, no del reloj de este equipo, que puede estar corrido. Solo se usa la
 * diferencia.
 */
export function cartState(cart: Cart, response: Response): CartState {
  const receivedAt = Date.now();
  const left = cart.reservationExpiresAt ? Date.parse(cart.reservationExpiresAt) - Date.parse(cart.serverTime) : null;
  return { cart, etag: response.headers.get("ETag") ?? "", receivedAt, expiresAt: left === null ? null : receivedAt + left };
}

/** La versión que va en el ETag, para saber si un aviso en vivo trae algo más nuevo. */
export const versionOf = ({ etag }: CartState) => Number(/\d+/.exec(etag)?.[0] ?? -1);

/** Mi carrito. La llave lleva la cuenta: si entra otra persona en esta pestaña, no ve el de antes. */
export const cartQuery = (userId: string) =>
  queryOptions({
    queryKey: ["quotes", "cart", userId] as const,
    queryFn: async () => {
      const { data, error, response } = await api.quotes.GET("/carts/me");
      if (!data) throw problemOf(error);
      return cartState(data, response);
    },
    // Pudo vencer, o cambiar en otro equipo, mientras miraba otra pestaña
    refetchOnWindowFocus: "always",
  });

export type Branch = MyRegistration["branches"][number];
export type Blocked = "no_business" | "in_review" | "closed" | "no_branches" | "suspended";

/** Las sucursales que pueden pedir o, si no hay ninguna, por qué no puede (12-ux-ui/cart.md, C2). */
export function accessOf(registration: MyRegistration | null): { blocked?: Blocked; branches: Branch[] } {
  if (!registration) return { blocked: "no_business", branches: [] };
  if (registration.status === "pending" || registration.status === "new_customer") return { blocked: "in_review", branches: [] };
  if (registration.status !== "approved") return { blocked: "closed", branches: [] };
  const enabled = registration.branches.filter((branch) => !branch.disabled);
  if (enabled.length === 0) return { blocked: "no_branches", branches: [] };
  const branches = enabled.filter((branch) => branch.canReserve && branch.customerId);
  return branches.length === 0 ? { blocked: "suspended", branches } : { branches };
}

export const boxesText = (boxes: number) => (boxes === 1 ? "1 caja" : `${boxes} cajas`);
export const availableText = (boxes: number) => (boxes === 1 ? "1 caja disponible" : `${boxes} cajas disponibles`);

export function adjustmentText({ productName, boxes }: Adjustment): string {
  return boxes === 0
    ? `De ${productName} no hay cajas disponibles. Sigue en tu carrito, sin cajas apartadas.`
    : `De ${productName} hay ${availableText(boxes)}. Ajustamos tu carrito a ${boxes}.`;
}

/** Por qué no se pudo, en palabras. {@code held} son las cajas de ese producto que ya tiene apartadas. */
export function problemText(problem: CartProblem, held = 0): string {
  if (problem.code === "stock_not_available" && problem.availableBoxes !== undefined) {
    const available = problem.availableBoxes;
    if (held > 0 && available <= held) return "Ya llevas todas las cajas disponibles.";
    if (available === 0) return "Ya no hay cajas disponibles.";
    const counting = held === 0 ? "" : held === 1 ? ", contando la que ya llevas" : `, contando las ${held} que ya llevas`;
    return `Solo hay ${availableText(available)}${counting}.`;
  }
  return problem.detail ?? problem.title;
}

/** Las cajas apartadas de una presentación: con la reserva vencida no hay ninguna. */
export const heldBoxes = (cart: Cart | undefined, presentationId: string) =>
  cart?.items.find((item) => item.presentationId === presentationId && item.status === "reserved")?.boxes ?? 0;
