import type { CustomersSchemas } from "@distrialdana/api-client";
import { keepPreviousData, queryOptions, useInfiniteQuery, useQuery } from "@tanstack/react-query";

import { api, problemOf } from "../api/api";
import { coverageQuery, type CoverageAgency } from "../api/coverage";

export type MyRegistration = CustomersSchemas["MyBusinessRegistration"];
export type RegistrationInput = CustomersSchemas["BusinessRegistrationInput"];
export type RegistrationStatus = CustomersSchemas["RegistrationStatus"];
export type RegistrationSummary = CustomersSchemas["BusinessRegistrationSummary"];
export type RegistrationReview = CustomersSchemas["BusinessRegistrationReview"];
export type ErpCustomer = CustomersSchemas["Customer"];
export type Incident = CustomersSchemas["Incident"];
export type Suspension = CustomersSchemas["Suspension"];
export type ErpChange = CustomersSchemas["ErpChange"];

export const customerKeys = {
  mine: ["customers", "my-registration"] as const,
  registrations: (status: string, page: number) => ["customers", "registrations", status, page] as const,
  registration: (id: string) => ["customers", "registration", id] as const,
  erpChanges: (exported: boolean, page: number) => ["customers", "erp-changes", exported, page] as const,
  customers: (filters: CustomerFilters) => ["customers", "list", filters] as const,
  customer: (id: string) => ["customers", "customer", id] as const,
  /** Las fichas de todos los clientes que se hayan visto. */
  anyCustomer: ["customers", "customer"] as const,
  incidents: (id: string) => ["customers", "incidents", id] as const,
  suspensions: (id: string) => ["customers", "suspensions", id] as const,
  anySuspensions: ["customers", "suspensions"] as const,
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
export const myRegistrationQuery = queryOptions({
  queryKey: customerKeys.mine,
  queryFn: async () => {
    const { data, error, response } = await api.customers.GET("/me/business-registration");
    if (response.status === 404) return null;
    if (!data) throw problemOf(error);
    return data;
  },
});

export function useMyRegistration() {
  return useQuery(myRegistrationQuery);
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
  return useQuery({ ...coverageQuery, select: coverageNames });
}

function coverageNames(items: CoverageAgency[]) {
  const agencies = new Map<number, string>();
  const municipalities = new Map<number, string>();
  for (const agency of items) {
    agencies.set(agency.agencyId, agency.name);
    for (const municipality of agency.municipalities) {
      municipalities.set(municipality.municipalityId, `${municipality.name}, ${municipality.departmentName}`);
    }
  }
  return { agencies, municipalities };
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

/** Los casos del negocio de ese cliente, los más nuevos primero (HU-CUS-003). */
export function useIncidents(id: string) {
  return useInfiniteQuery({
    queryKey: customerKeys.incidents(id),
    initialPageParam: undefined as string | undefined,
    queryFn: async ({ pageParam }) => {
      const { data, error } = await api.customers.GET("/customers/{customerId}/incidents", {
        params: { path: { customerId: id }, query: { limit: 20, after: pageParam } },
      });
      if (!data) throw problemOf(error);
      return data;
    },
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });
}

/** Las suspensiones de las reservas del negocio, la activa primero. Solo para el administrador. */
export function useSuspensions(id: string) {
  return useQuery({
    queryKey: customerKeys.suspensions(id),
    queryFn: async () => {
      const { data, error } = await api.customers.GET("/customers/{customerId}/reservation-suspensions", { params: { path: { customerId: id } } });
      if (!data) throw problemOf(error);
      return data.items;
    },
  });
}
