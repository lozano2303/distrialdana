import type { CustomersSchemas } from "@distrialdana/api-client";
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { api, problemOf } from "../api/api";

export type MyRegistration = CustomersSchemas["MyBusinessRegistration"];
export type RegistrationInput = CustomersSchemas["BusinessRegistrationInput"];
export type RegistrationStatus = CustomersSchemas["RegistrationStatus"];
export type RegistrationSummary = CustomersSchemas["BusinessRegistrationSummary"];
export type RegistrationReview = CustomersSchemas["BusinessRegistrationReview"];
export type ErpCustomer = CustomersSchemas["Customer"];
export type ErpChange = CustomersSchemas["ErpChange"];

export const customerKeys = {
  mine: ["customers", "my-registration"] as const,
  registrations: (status: string, page: number) => ["customers", "registrations", status, page] as const,
  registration: (id: string) => ["customers", "registration", id] as const,
  erpChanges: (exported: boolean, page: number) => ["customers", "erp-changes", exported, page] as const,
  customers: (filters: CustomerFilters) => ["customers", "list", filters] as const,
  customer: (id: string) => ["customers", "customer", id] as const,
  coverage: ["locations", "coverage"] as const,
};

/** Los filtros de la lista de clientes, como van en la URL. */
export interface CustomerFilters {
  q: string;
  agencyId: string;
  active: string;
  sort: string;
  page: number;
}

export const STATUS_LABEL: Record<RegistrationStatus, string> = {
  pending: "En revisión",
  new_customer: "En cartera",
  approved: "Aprobado",
  rejected: "Rechazado",
  revoked: "Retirado",
};

/** El registro de mi negocio; null si todavía no lo he registrado. */
export function useMyRegistration() {
  return useQuery({
    queryKey: customerKeys.mine,
    queryFn: async () => {
      const { data, error, response } = await api.customers.GET("/me/business-registration");
      if (response.status === 404) return null;
      if (!data) throw problemOf(error);
      return data;
    },
  });
}

/** Los registros por revisar, con los filtros de la lista. */
export function useRegistrations(status: string, page: number) {
  return useQuery({
    queryKey: customerKeys.registrations(status, page),
    queryFn: async () => {
      const { data, error } = await api.customers.GET("/business-registrations", {
        params: { query: { status: (status || undefined) as RegistrationStatus | undefined, page, size: 20 } },
      });
      if (!data) throw problemOf(error);
      return data;
    },
    placeholderData: keepPreviousData,
  });
}

/** Un registro con su versión (ETag), para el If-Match de aprobar, pasar a cartera o rechazar. */
export function useRegistration(id: string) {
  return useQuery({
    queryKey: customerKeys.registration(id),
    queryFn: async () => {
      const { data, error, response } = await api.customers.GET("/business-registrations/{registrationId}", {
        params: { path: { registrationId: id } },
      });
      if (!data) throw problemOf(error);
      return { review: data, etag: response.headers.get("ETag") ?? "" };
    },
  });
}

export function useErpChanges(exported: boolean, page: number) {
  return useQuery({
    queryKey: customerKeys.erpChanges(exported, page),
    queryFn: async () => {
      const { data, error } = await api.customers.GET("/erp-changes", { params: { query: { exported, page, size: 50 } } });
      if (!data) throw problemOf(error);
      return data;
    },
    placeholderData: keepPreviousData,
  });
}

/**
 * Los nombres de las agencias y de los municipios que atienden, de la cobertura pública (04-locations, GET /coverage).
 * Un municipio sin agencia no sale ahí: se muestra con su número.
 */
export function useCoverageNames() {
  return useQuery({
    queryKey: customerKeys.coverage,
    queryFn: async () => {
      const { data, error } = await api.locations.GET("/coverage");
      if (!data) throw problemOf(error);
      const agencies = new Map<number, string>();
      const municipalities = new Map<number, string>();
      for (const agency of data.items) {
        agencies.set(agency.agencyId, agency.name);
        for (const municipality of agency.municipalities) {
          municipalities.set(municipality.municipalityId, `${municipality.name}, ${municipality.departmentName}`);
        }
      }
      return { agencies, municipalities };
    },
    staleTime: 5 * 60_000,
  });
}

/** HU-CUS-001: los clientes con los filtros de la lista. */
export function useCustomers(filters: CustomerFilters) {
  return useQuery({
    queryKey: customerKeys.customers(filters),
    queryFn: async () => {
      const { data, error } = await api.customers.GET("/customers", {
        params: {
          query: {
            q: filters.q || undefined,
            agencyId: filters.agencyId ? Number(filters.agencyId) : undefined,
            active: filters.active ? filters.active === "true" : undefined,
            sort: filters.sort || undefined,
            page: filters.page,
            size: 20,
          },
        },
      });
      if (!data) throw problemOf(error);
      return data;
    },
    placeholderData: keepPreviousData,
  });
}

export function useCustomer(id: string) {
  return useQuery({
    queryKey: customerKeys.customer(id),
    queryFn: async () => {
      const { data, error } = await api.customers.GET("/customers/{customerId}", { params: { path: { customerId: id } } });
      if (!data) throw problemOf(error);
      return data;
    },
  });
}
