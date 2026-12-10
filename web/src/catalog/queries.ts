import type { CatalogSchemas } from "@distrialdana/api-client";
import { keepPreviousData, useInfiniteQuery, useQuery } from "@tanstack/react-query";

import { api, problemOf } from "../api/api";

export type Line = CatalogSchemas["Line"];
export type Partner = CatalogSchemas["Partner"];
export type ProductSummary = CatalogSchemas["ProductSummary"];
export type Product = CatalogSchemas["Product"];
export type Presentation = CatalogSchemas["Presentation"];
export type ProductImage = CatalogSchemas["ProductImage"];
export type LineShowcase = CatalogSchemas["LineShowcase"];

/** Lo que filtra la lista de productos; todo es opcional. */
export interface ProductFilter {
  q?: string;
  partnerId?: number;
  categoryId?: number;
  segmentId?: number;
  brandId?: number;
}

const PAGE_SIZE = 20;

// La clasificación y los aliados cambian poco (la API los manda con 5 minutos de caché)
const SLOW = 5 * 60_000;

export const catalogKeys = {
  lines: (partnerId?: number) => ["catalog", "lines", partnerId ?? null] as const,
  partners: (lineId?: number) => ["catalog", "partners", lineId ?? null] as const,
  products: (filter: ProductFilter) => ["catalog", "products", filter] as const,
  productPage: (slug: string, signedIn: boolean) => ["catalog", "product-page", slug, signedIn] as const,
};

/** Las líneas con sus categorías y segmentos; con {@code partnerId}, solo donde ese aliado tiene productos. */
export function useLines(partnerId?: number) {
  return useQuery({
    queryKey: catalogKeys.lines(partnerId),
    queryFn: async () => {
      const { data, error } = await api.catalog.GET("/lines", { params: { query: { partnerId } } });
      if (!data) throw problemOf(error);
      return data.items;
    },
    staleTime: SLOW,
  });
}

/** Los aliados de una línea, o de todas. */
export function usePartners(lineId?: number) {
  return useQuery({
    queryKey: catalogKeys.partners(lineId),
    queryFn: async () => {
      const { data, error } = await api.catalog.GET("/partners", { params: { query: { lineId } } });
      if (!data) throw problemOf(error);
      return data.items;
    },
    staleTime: SLOW,
  });
}

/** Las imágenes de cada línea para el inicio (E4). La API las cambia una vez al día. */
export function useLineShowcase() {
  return useQuery({
    queryKey: ["catalog", "lines", "showcase"],
    queryFn: async () => {
      const { data, error } = await api.catalog.GET("/lines/showcase");
      if (!data) throw problemOf(error);
      return data.items;
    },
    staleTime: 60 * 60_000,
  });
}

/** Los productos de a 20, con "Cargar más". Sin filtro ni búsqueda no se pide nada. */
export function useProducts(filter: ProductFilter, enabled = true) {
  return useInfiniteQuery({
    queryKey: catalogKeys.products(filter),
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.catalog.GET("/products", { params: { query: { ...filter, page: pageParam, size: PAGE_SIZE } } });
      if (!data) throw problemOf(error);
      return data;
    },
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page.number + 1 < last.page.totalPages ? last.page.number + 1 : undefined),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/**
 * El detalle por su URL pública. Con sesión trae las cajas disponibles: la llave cambia con la sesión para no mostrar
 * lo que se pidió sin ella. Un 404 da {@code null}.
 */
export function useProductPage(slug: string, signedIn: boolean) {
  return useQuery({
    queryKey: catalogKeys.productPage(slug, signedIn),
    queryFn: async () => {
      const { data, error, response } = await api.catalog.GET("/product-pages/{slug}", { params: { path: { slug } } });
      if (response.status === 404) return null;
      if (!data) throw problemOf(error);
      return data;
    },
  });
}
