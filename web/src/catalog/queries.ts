import type { CatalogSchemas } from "@distrialdana/api-client";
import { keepPreviousData, queryOptions, useInfiniteQuery, useQuery, useQueryClient } from "@tanstack/react-query";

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
  /** Para que "agotado" sea de esa agencia: la de la sucursal que escogió el cliente. */
  agencyId?: number;
}

const PAGE_SIZE = 20;

// La clasificación y los aliados cambian poco (la API los manda con 5 minutos de caché)
const SLOW = 5 * 60_000;

export const catalogKeys = {
  lines: (partnerId?: number) => ["catalog", "lines", partnerId ?? null] as const,
  partners: (lineId?: number) => ["catalog", "partners", lineId ?? null] as const,
  productLists: ["catalog", "products"] as const,
  products: (filter: ProductFilter) => ["catalog", "products", filter] as const,
  productPages: ["catalog", "product-page"] as const,
  productPage: (slug: string, signedIn: boolean, agencyId?: number) => ["catalog", "product-page", slug, signedIn, agencyId ?? null] as const,
};

/**
 * Pregunta con la agencia del cliente y, si ya no lo atiende (403: le cambiaron la sucursal o se la deshabilitaron),
 * otra vez sin ella: el catálogo se sigue viendo, sin el número de cajas.
 */
async function forAgency<T extends { response: Response }>(agencyId: number | undefined, ask: (agencyId?: number) => Promise<T>): Promise<T> {
  const answer = await ask(agencyId);
  return agencyId !== undefined && answer.response.status === 403 ? ask() : answer;
}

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
      const { data, error } = await forAgency(filter.agencyId, (agencyId) =>
        api.catalog.GET("/products", { params: { query: { ...filter, agencyId, page: pageParam, size: PAGE_SIZE } } }),
      );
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
 * El detalle por su URL pública. Con la agencia trae las cajas disponibles: la llave cambia con ella y con la sesión
 * para no mostrar lo que se pidió de otra forma. Un 404 da {@code null}.
 */
export const productPageQuery = (slug: string, signedIn: boolean, agencyId?: number) =>
  queryOptions({
    queryKey: catalogKeys.productPage(slug, signedIn, agencyId),
    queryFn: async () => {
      const { data, error, response } = await forAgency(agencyId, (agency) =>
        api.catalog.GET("/product-pages/{slug}", { params: { path: { slug }, query: { agencyId: agency } } }),
      );
      if (response.status === 404) return null;
      if (!data) throw problemOf(error);
      return data;
    },
  });

/**
 * Con agencia, al abrirla se vuelve a pedir aunque sea reciente: mientras no se veía, nadie escuchaba sus cajas
 * (useProductStock).
 */
export function useProductPage(slug: string, signedIn: boolean, agencyId: number | undefined, enabled: boolean) {
  return useQuery({ ...productPageQuery(slug, signedIn, agencyId), enabled, ...(agencyId === undefined ? {} : { staleTime: 0 }) });
}

/** Pone en el detalle las cajas que llegan en vivo, sin volver a pedirlo (12-ux-ui/cart.md#en-vivo). */
export function useProductStock(slug: string, signedIn: boolean, agencyId: number | undefined) {
  const queryClient = useQueryClient();
  return (presentationId: string, availableBoxes: number) => {
    const { queryKey } = productPageQuery(slug, signedIn, agencyId);
    queryClient.setQueryData(queryKey, (product) =>
      product && {
        ...product,
        presentations: product.presentations.map((presentation) =>
          presentation.presentationId === presentationId ? { ...presentation, availableBoxes, soldOut: availableBoxes === 0 } : presentation,
        ),
      },
    );
    // Una consulta que venía en camino pudo leer las cajas de antes
    if (queryClient.isFetching({ queryKey }) > 0) void queryClient.invalidateQueries({ queryKey });
  };
}
