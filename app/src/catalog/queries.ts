// El catálogo: de la copia descargada si la hay, con o sin internet (HU-CAT-005); si no, de las rutas públicas de
// 05-catalog. Ninguna trae precios; las cajas disponibles sí llegan con sesión, y la app no las muestra (HU-CAT-004).
import type { CatalogSchemas } from "@distrialdana/api-client";
import { keepPreviousData, useInfiniteQuery, useQuery } from "@tanstack/react-query";

import { api, problemOf } from "../api/api";
import { useOfflineCatalog } from "../offline/OfflineCatalog";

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

/** {@code source} es "api" o la versión de la copia descargada: al cambiar la copia, se lee de nuevo. */
export const catalogKeys = {
  partners: (source: string) => ["catalog", source, "partners"] as const,
  lines: (source: string, partnerId: number) => ["catalog", source, "lines", partnerId] as const,
  products: (source: string, filter: ProductFilter) => ["catalog", source, "products", filter] as const,
  product: (source: string, slug: string) => ["catalog", source, "product", slug] as const,
};

/** De dónde se lee: la copia descargada, si hay. */
function useSource() {
  const { local, version } = useOfflineCatalog();
  return { local, source: local ? `local-${version}` : "api" };
}

/** Todos los aliados, de todas las líneas. */
export function usePartners() {
  const { local, source } = useSource();
  return useQuery({
    queryKey: catalogKeys.partners(source),
    queryFn: async () => {
      if (local) return local.partners();
      const { data, error } = await api.catalog.GET("/partners");
      if (!data) throw problemOf(error);
      return data.items;
    },
    staleTime: SLOW,
  });
}

/** Los segmentos donde el aliado tiene productos, en el orden de sus categorías. */
export function useSegments(partnerId: number) {
  const { local, source } = useSource();
  return useQuery({
    queryKey: catalogKeys.lines(source, partnerId),
    queryFn: async () => {
      if (local) return local.segments(partnerId);
      const { data, error } = await api.catalog.GET("/lines", { params: { query: { partnerId } } });
      if (!data) throw problemOf(error);
      return data.items.flatMap((line) => line.categories.flatMap((category) => category.segments));
    },
    staleTime: SLOW,
  });
}

/** Los productos de a 20, con "Cargar más". Con {@code enabled} en false no pide nada (búsqueda vacía). */
export function useProducts(filter: ProductFilter, enabled = true) {
  const { local, source } = useSource();
  return useInfiniteQuery({
    queryKey: catalogKeys.products(source, filter),
    queryFn: async ({ pageParam }) => {
      if (local) return local.products(filter, pageParam, PAGE_SIZE);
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
  const { local, source } = useSource();
  return useQuery({
    queryKey: catalogKeys.product(source, slug),
    queryFn: async () => {
      if (local) return local.productBySlug(slug);
      const { data, error, response } = await api.catalog.GET("/product-pages/{slug}", { params: { path: { slug } } });
      if (response.status === 404) return null;
      if (!data) throw problemOf(error);
      return data;
    },
  });
}
