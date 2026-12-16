import type { QuotesSchemas } from "@distrialdana/api-client";
import { queryOptions } from "@tanstack/react-query";

import { api, problemOf } from "../api/api";

export type Order = QuotesSchemas["Order"];
type Attempt = Order["payment"]["lastAttemptStatus"];

export const orderKeys = {
  one: (orderId: string) => ["quotes", "orders", "one", orderId] as const,
};

/** Un pedido: el cliente ve los suyos y el asesor los de sus cotizaciones. Uno ajeno responde 404. */
export const orderQuery = (orderId: string) =>
  queryOptions({
    queryKey: orderKeys.one(orderId),
    queryFn: async () => {
      const { data, error } = await api.quotes.GET("/orders/{orderId}", { params: { path: { orderId } } });
      if (!data) throw problemOf(error);
      return data;
    },
  });

/** Abre un intento en la pasarela y devuelve su página de pago (12-ux-ui/quote-confirm.md, C3). */
export async function startPayment(orderId: string): Promise<string> {
  const { data, error } = await api.quotes.POST("/orders/{orderId}/payments", { params: { path: { orderId } } });
  if (!data) throw problemOf(error);
  return data.redirectUrl;
}

/**
 * Lo que dice el recibo del pago: con transferencia, qué pasó con el último intento. Quien decide si se pagó es la
 * pasarela; el recibo se actualiza solo.
 */
export function paymentText({ paymentMethod, payment }: Order): string {
  if (paymentMethod === "cash_on_delivery") return "Contra entrega";
  if (payment.state === "paid") return "Pago aprobado";
  const attempt: Record<NonNullable<Attempt>, string> = {
    pending: "Esperando el pago…",
    approved: "Pago aprobado",
    declined: "Tu banco rechazó el pago",
    failed: "No se pudo procesar el pago",
    cancelled: "No terminaste el pago",
    refunded: "Te devolvimos el pago",
  };
  return payment.lastAttemptStatus ? attempt[payment.lastAttemptStatus] : "Pendiente de pago";
}

/** Con transferencia y sin pago aprobado se puede pagar; después del primer intento, "otra vez". */
export function payLabel({ paymentMethod, payment }: Order): string | null {
  if (paymentMethod !== "bank_transfer" || payment.state === "paid") return null;
  return payment.lastAttemptStatus ? "Pagar otra vez" : "Pagar ahora";
}

/** "Neiva, Huila" → "Neiva". */
export const townOf = (name: string | null | undefined) => (name ?? "").split(",")[0];

/** Dónde se entrega: la sucursal o la otra dirección. */
export function deliveryText(order: Order): string {
  return order.deliveryType === "other_address"
    ? `${order.deliveryAddress ?? ""} · ${townOf(order.deliveryMunicipalityName)}`
    : `${order.branch.address} · ${townOf(order.branch.municipalityName)}`;
}

/**
 * La ventana de la pasarela se abre en blanco dentro del clic, porque el navegador bloquea las que se abren después
 * de esperar al servidor; cuando llega la dirección, va a la página de pago.
 */
export function blankPaymentWindow(): Window | null {
  return window.open("", "_blank");
}
