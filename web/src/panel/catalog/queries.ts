import type { CatalogSchemas } from "@distrialdana/api-client";
import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";

import { api, problemOf } from "../../api/api";
import { editedWithVersion } from "../../api/versioned";

export type Product = CatalogSchemas["Product"];
export type Presentation = CatalogSchemas["Presentation"];
export type ProductImage = CatalogSchemas["ProductImage"];
export type Line = CatalogSchemas["Line"];
export type Partner = CatalogSchemas["Partner"];

/** El producto y su versión (ETag): cada cambio del producto o sus presentaciones pide el If-Match y la sube. */
export interface Versioned {
  product: Product;
  etag: string;
}

// Todo bajo "catalog": al cambiar algo en el panel se invalida también lo que ve el público en esta pestaña
export const adminKeys = {
  all: ["catalog"] as const,
  products: (q: string, page: number) => ["catalog", "admin", "products", q, page] as const,
  product: (productId: string) => ["catalog", "admin", "product", productId] as const,
  lines: ["catalog", "admin", "lines"] as const,
  partners: ["catalog", "admin", "partners"] as const,
};

/** Los productos, también los inactivos (solo el administrador), de a 20. */
export function useAdminProducts(q: string, page: number) {
  return useQuery({
    queryKey: adminKeys.products(q, page),
    queryFn: async () => {
      const { data, error } = await api.catalog.GET("/products", {
        params: { query: { q: q || undefined, page, size: 20, sort: "name,asc", includeInactive: true } },
      });
      if (!data) throw problemOf(error);
      return data;
    },
    placeholderData: keepPreviousData,
  });
}

export function useAdminProduct(productId: string) {
  return useQuery({
    queryKey: adminKeys.product(productId),
    queryFn: async (): Promise<Versioned> => {
      const { data, error, response } = await api.catalog.GET("/products/{productId}", {
        params: { path: { productId }, query: { includeInactive: true } },
      });
      if (!data) throw problemOf(error);
      return { product: data, etag: response.headers.get("ETag") ?? "" };
    },
    ...editedWithVersion,
  });
}

/** Las líneas con todas sus categorías y segmentos, también los inactivos. */
export function useAdminLines() {
  return useQuery({
    queryKey: adminKeys.lines,
    queryFn: async () => {
      const { data, error } = await api.catalog.GET("/lines", { params: { query: { includeInactive: true } } });
      if (!data) throw problemOf(error);
      return data.items;
    },
  });
}

/** Todos los aliados con todas sus marcas, también los inactivos. */
export function useAdminPartners() {
  return useQuery({
    queryKey: adminKeys.partners,
    queryFn: async () => {
      const { data, error } = await api.catalog.GET("/partners", { params: { query: { includeInactive: true } } });
      if (!data) throw problemOf(error);
      return data.items;
    },
  });
}

/**
 * Guarda en la caché el producto con su versión nueva, para que el siguiente cambio mande el If-Match correcto, y
 * marca como viejo lo demás del catálogo (listas del panel y del público).
 */
export function useSaveVersion(productId: string) {
  const queryClient = useQueryClient();
  return (update: (current: Product) => Product, etag: string | null) => {
    queryClient.setQueryData<Versioned>(adminKeys.product(productId), (current) =>
      current ? { product: update(current.product), etag: etag ?? current.etag } : current,
    );
    void queryClient.invalidateQueries({ queryKey: adminKeys.all, predicate: (query) => query.queryKey[2] !== "product" });
  };
}

/** Una dirección para la URL a partir del nombre: minúsculas, sin tildes y con guiones (ck_product_slug_format). */
export function slugify(text: string): string {
  return text
    .normalize("NFD")
    .replace(/\p{M}/gu, "")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "")
    .slice(0, 180)
    .replace(/-+$/g, "");
}
