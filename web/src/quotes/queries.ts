import type { QuotesSchemas } from "@distrialdana/api-client";
import { queryOptions } from "@tanstack/react-query";

import { api, problemOf } from "../api/api";

export type Quote = QuotesSchemas["Quote"];
export type QuoteSummary = QuotesSchemas["QuoteSummary"];
export type QuoteStatus = QuotesSchemas["QuoteStatus"];

/** De a cuántas se listan (12-ux-ui/quote-request.md, S2). */
export const PAGE_SIZE = 20;

export const quoteKeys = {
  all: ["quotes", "quotes"] as const,
  page: (page: number) => ["quotes", "quotes", "page", page] as const,
  one: (quoteId: string) => ["quotes", "quotes", "one", quoteId] as const,
};

/** El estado siempre en texto, no solo en color. En revisión dice lo que espera el cliente. */
export const STATUS_TEXT: Record<QuoteStatus, string> = {
  in_review: "Esperando al asesor",
  priced: "Cotizada",
  ordered: "Pedido",
  cancelled: "Cancelada",
  returned_to_cart: "Devuelta al carrito",
};

export const isOpen = (status: QuoteStatus) => status === "in_review" || status === "priced";

/** Mis cotizaciones, la más nueva primero. {@code page} empieza en 0. */
export const myQuotesQuery = (page: number) =>
  queryOptions({
    queryKey: quoteKeys.page(page),
    queryFn: async () => {
      const { data, error } = await api.quotes.GET("/quotes", { params: { query: { page, size: PAGE_SIZE } } });
      if (!data) throw problemOf(error);
      return data;
    },
  });

/** Una de mis cotizaciones. La de otra cuenta responde 404, igual que una que no existe. */
export const quoteQuery = (quoteId: string) =>
  queryOptions({
    queryKey: quoteKeys.one(quoteId),
    queryFn: async () => {
      const { data, error } = await api.quotes.GET("/quotes/{quoteId}", { params: { path: { quoteId } } });
      if (!data) throw problemOf(error);
      return data;
    },
  });

const dayFormat = new Intl.DateTimeFormat("es-CO", { day: "numeric", month: "short", year: "numeric" });

/** "14 dic 2026": el formato de es-CO trae "de" y a veces el punto de la abreviatura. */
export function formatDay(value: string): string {
  const parts = dayFormat.formatToParts(new Date(value));
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find((p) => p.type === type)?.value.replace(".", "") ?? "";
  return `${part("day")} ${part("month")} ${part("year")}`;
}

const timeFormat = new Intl.DateTimeFormat("es-CO", { hour: "numeric", minute: "2-digit" });

/** "14 dic 2026, 3:20 p. m." */
export const formatMoment = (value: string) => `${formatDay(value)}, ${timeFormat.format(new Date(value))}`;

/** "3:20 p. m." */
export const formatHour = (value: string) => timeFormat.format(new Date(value));

/** Si cae hoy en este equipo. */
export const isToday = (value: string, now = Date.now()) => new Date(value).toDateString() === new Date(now).toDateString();

/** Un plazo: "las 3:20 p. m." si es hoy y "el 16 dic 2026, 7:45 a. m." si no. */
export const deadlineText = (value: string, now = Date.now()) =>
  isToday(value, now) ? `las ${formatHour(value)}` : `el ${formatMoment(value)}`;

/** Faltando 30 minutos o menos, por el reloj: la pantalla no conoce el horario laboral (quote-deadlines.md, Q2). */
export const isDueSoon = (value: string, now = Date.now()) => new Date(value).getTime() - now <= 30 * 60_000;

export const branchText = ({ branch }: QuoteSummary) => `${branch.address} · ${branch.municipalityName.split(",")[0]}`;

/** "$ 152.320": pesos enteros con punto de miles, como se escriben en Colombia. */
export function formatPesos(value: string | number): string {
  const pesos = Math.round(Number(value));
  const digits = String(Math.abs(pesos)).replace(/\B(?=(\d{3})+(?!\d))/g, ".");
  return `$ ${pesos < 0 ? "-" : ""}${digits}`;
}

/** "19.00" → "19"; "8.50" → "8,5". */
export const percentText = (rate: string) => String(Number(rate)).replace(".", ",");

/** El IVA del subtotal, redondeado al peso, como lo calcula el servidor (12-ux-ui/quote-pricing.md#reglas). */
export const taxOf = (subtotal: number, rate: string) => Math.round((subtotal * Number(rate)) / 100);
