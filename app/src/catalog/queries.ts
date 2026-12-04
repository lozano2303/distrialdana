// El catálogo con internet, con las rutas públicas de 05-catalog. Ninguna trae precios; las cajas disponibles sí
// llegan con sesión, y la app no las muestra (HU-CAT-004: sin precios ni stock).
import type { CatalogSchemas } from "@distrialdana/api-client";
import { keepPreviousData, useInfiniteQuery, useQuery } from "@tanstack/react-query";

import { api, problemOf } from "../api/api";

export type Partner = CatalogSchemas["Partner"];
export type Line = CatalogSchemas["Line"];
export type ProductSummary = CatalogSchemas["ProductSummary"];
export type Product = CatalogSchemas["Product"];

export interface ProductFilter {
  q?: string;
  partnerId?: number;
  segmentId?: number;
}

const PAGE_SIZE = 20;
// La clasificación y los aliados cambian poco (la API los manda con 5 minutos de caché)
const SLOW = 5 * 60_000;

export const catalogKeys = {
  partners: () => ["catalog", "partners"] as const,
  lines: (partnerId: number) => ["catalog", "lines", partnerId] as const,
  products: (filter: ProductFilter) => ["catalog", "products", filter] as const,
  product: (slug: string) => ["catalog", "product", slug] as const,
};

/** Todos los aliados, de todas las líneas. */
export function usePartners() {
  return useQuery({
    queryKey: catalogKeys.partners(),
    queryFn: async () => {
      const { data, error } = await api.catalog.GET("/partners");
      if (!data) throw problemOf(error);
      return data.items;
    },
    staleTime: SLOW,
  });
}

/** Los segmentos donde el aliado tiene productos, en el orden de sus categorías. */
export function useSegments(partnerId: number) {
  return useQuery({
    queryKey: catalogKeys.lines(partnerId),
    queryFn: async () => {
      const { data, error } = await api.catalog.GET("/lines", { params: { query: { partnerId } } });
      if (!data) throw problemOf(error);
      return data.items.flatMap((line) => line.categories.flatMap((category) => category.segments));
    },
    staleTime: SLOW,
  });
}

/** Los productos de a 20, con "Cargar más". Con {@code enabled} en false no pide nada (búsqueda vacía). */
export function useProducts(filter: ProductFilter, enabled = true) {
  return useInfiniteQuery({
    queryKey: catalogKeys.products(filter),
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.catalog.GET("/products", {
        params: { query: { ...filter, page: pageParam, size: PAGE_SIZE } },
      });
      if (!data) throw problemOf(error);
      return data;
    },
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page.number + 1 < last.page.totalPages ? last.page.number + 1 : undefined),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** El detalle de un producto por su URL pública. Un 404 da {@code null}. */
export function useProduct(slug: string) {
  return useQuery({
    queryKey: catalogKeys.product(slug),
    queryFn: async () => {
      const { data, error, response } = await api.catalog.GET("/product-pages/{slug}", { params: { path: { slug } } });
      if (response.status === 404) return null;
      if (!data) throw problemOf(error);
      return data;
    },
  });
}
