import type { CustomersSchemas } from "@distrialdana/api-client";
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { api, problemOf } from "../../api/api";

export type ChangeStatus = CustomersSchemas["BusinessChangeStatus"];
export type ChangeReview = CustomersSchemas["BusinessChangeReview"];

export const CHANGE_STATUS_LABEL: Record<ChangeStatus, string> = {
  pending: "En revisión",
  new_customer: "En cartera",
  approved: "Aprobado",
  rejected: "Rechazado",
  cancelled: "Cancelado",
};

export const CHANGE_TYPE_LABEL: Record<CustomersSchemas["BusinessChangeType"], string> = {
  main_info: "Razón social y nombre",
  branch_update: "Datos de una sucursal",
  new_branch: "Sucursal nueva",
};

export const changeKeys = {
  list: (status: string, page: number, size: number) => ["customers", "business-changes", status, page, size] as const,
  one: (id: string) => ["customers", "business-change", id] as const,
};

/** HU-CUS-005 CA4: los cambios por revisar, los más viejos primero. Sin estado, los abiertos. */
export function useBusinessChangeList(status: string, page: number, size = 20, enabled = true) {
  return useQuery({
    queryKey: changeKeys.list(status, page, size),
    enabled,
    queryFn: async () => {
      const { data, error } = await api.customers.GET("/business-changes", {
        params: { query: { status: (status || undefined) as ChangeStatus | undefined, page, size } },
      });
      if (!data) throw problemOf(error);
      return data;
    },
    placeholderData: keepPreviousData,
  });
}

/** Un cambio con su versión (ETag), para el If-Match de aprobar, pasar a cartera o rechazar. */
export function useBusinessChange(id: string) {
  return useQuery({
    queryKey: changeKeys.one(id),
    queryFn: async () => {
      const { data, error, response } = await api.customers.GET("/business-changes/{changeId}", { params: { path: { changeId: id } } });
      if (!data) throw problemOf(error);
      return { review: data, etag: response.headers.get("ETag") ?? "" };
    },
  });
}
