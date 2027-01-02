import { queryOptions, type QueryClient } from "@tanstack/react-query";

import { api, problemOf } from "../../api/api";
import type { Quote, QuoteStatus } from "../../quotes/queries";

/** De a cuántas se listan (12-ux-ui/quote-pricing.md, P1). */
export const PAGE_SIZE = 20;

/** Las mías se piden de una vez, para saber cuáles tomó (el detalle no dice quién, solo el nombre). */
const MINE_SIZE = 100;

export type View = "pending" | "mine";

export const deskKeys = {
  all: ["quotes", "desk"] as const,
  list: (view: View, size: number) => ["quotes", "desk", "list", view, size] as const,
  one: (quoteId: string) => ["quotes", "desk", "one", quoteId] as const,
};

/** Para el personal el estado dice en qué va la cotización, no qué espera el cliente. */
export const DESK_STATUS: Record<QuoteStatus, string> = {
  in_review: "Sin cotizar",
  priced: "Cotizada",
  ordered: "Pedido",
  cancelled: "Cancelada",
  returned_to_cart: "Devuelta al carrito",
};

export const listQuery = (view: View, size = PAGE_SIZE) =>
  queryOptions({
    queryKey: deskKeys.list(view, size),
    queryFn: async () => {
      const { data, error } = await api.quotes.GET("/quotes", { params: { query: { view, page: 0, size } } });
      if (!data) throw problemOf(error);
      return data;
    },
  });

/** Las que tomó, para saber si la que mira es suya. */
export const mineQuery = () => listQuery("mine", MINE_SIZE);

/** Una cotización con su versión, que poner precios pide en If-Match. */
export interface Versioned {
  quote: Quote;
  etag: string;
}

export const deskQuoteQuery = (quoteId: string) =>
  queryOptions({
    queryKey: deskKeys.one(quoteId),
    queryFn: async (): Promise<Versioned> => {
      const { data, error, response } = await api.quotes.GET("/quotes/{quoteId}", { params: { path: { quoteId } } });
      if (!data) throw problemOf(error);
      return { quote: data, etag: response.headers.get("ETag") ?? "" };
    },
  });

/** Guarda lo que respondió tomar, devolver o poner precios, y vuelve a pedir las listas. */
export function store(queryClient: QueryClient, quote: Quote, response: Response): void {
  queryClient.setQueryData(deskKeys.one(quote.quoteId), { quote, etag: response.headers.get("ETag") ?? "" });
  void queryClient.invalidateQueries({ queryKey: ["quotes", "desk", "list"] });
}

/** Lo que se le dice al asesor cuando ya no puede tomarla o cotizarla (12-ux-ui/quote-pricing.md, P2). */
export function conflictText(error: unknown): string | null {
  const problem = problemOf(error) as ReturnType<typeof problemOf> & { advisorName?: string; quoteStatus?: QuoteStatus };
  if (problem.code === "quote_already_taken") return `${problem.advisorName ?? "Otro asesor"} ya tomó esta solicitud.`;
  if (problem.code === "quote_closed") return problem.quoteStatus === "cancelled" ? "El cliente canceló esta solicitud." : "Esta solicitud ya terminó.";
  if (problem.code === "quote_not_in_review") return "Esta cotización ya tiene precios.";
  return null;
}

export type CancelReason = "customer_inactive" | "possible_false_order";

/** Los motivos del asesor para cancelar (12-ux-ui/quote-advisor-cancel.md, V2). */
export const CANCEL_REASONS: readonly { value: CancelReason; label: string }[] = [
  { value: "customer_inactive", label: "El cliente no respondió" },
  { value: "possible_false_order", label: "Posible orden falsa" },
];

export const boxesAndProducts = (quote: { totalBoxes: number; totalItems?: number }) => {
  const boxes = quote.totalBoxes === 1 ? "1 caja" : `${quote.totalBoxes} cajas`;
  const items = quote.totalItems ?? 0;
  return `${boxes} · ${items === 1 ? "1 producto" : `${items} productos`}`;
};
