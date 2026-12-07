import type { LocationsSchemas } from "@distrialdana/api-client";
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { api, problemOf } from "../../api/api";
import { editedWithVersion } from "../../api/versioned";

export type Agency = LocationsSchemas["Agency"];
export type Municipality = LocationsSchemas["Municipality"];
export type StaffMember = LocationsSchemas["StaffMember"];

export const locationKeys = {
  agencies: ["locations", "agencies"] as const,
  agency: (agencyId: number) => ["locations", "agency", agencyId] as const,
  staff: (agencyId: number) => ["locations", "agency", agencyId, "staff"] as const,
  municipalities: (q: string) => ["locations", "municipalities", q] as const,
};

export function useAgencies() {
  return useQuery({
    queryKey: locationKeys.agencies,
    queryFn: async () => {
      const { data, error } = await api.locations.GET("/agencies");
      if (!data) throw problemOf(error);
      return data.items;
    },
  });
}

/** Una agencia con su versión (ETag), para el If-Match de los cambios. */
export function useAgency(agencyId: number) {
  return useQuery({
    queryKey: locationKeys.agency(agencyId),
    queryFn: async () => {
      const { data, error, response } = await api.locations.GET("/agencies/{agencyId}", { params: { path: { agencyId } } });
      if (!data) throw problemOf(error);
      return { agency: data, etag: response.headers.get("ETag") ?? "" };
    },
    enabled: Number.isInteger(agencyId),
    ...editedWithVersion,
  });
}

/** Busca municipios con o sin tildes; trae qué agencia atiende cada uno. Desde 2 letras. */
export function useMunicipalities(q: string) {
  const term = q.trim();
  return useQuery({
    queryKey: locationKeys.municipalities(term),
    queryFn: async () => {
      // La API responde con Cache-Control de 5 minutos (para la web pública). En el panel la cobertura recién
      // cambiada tiene que verse ya, así que el navegador revalida en vez de usar su copia.
      const { data, error } = await api.locations.GET("/municipalities", { params: { query: { q: term, size: 8 } }, cache: "no-cache" });
      if (!data) throw problemOf(error);
      return data.items;
    },
    enabled: term.length >= 2,
    placeholderData: keepPreviousData,
    staleTime: 60_000,
  });
}

export const byName = (a: { name: string }, b: { name: string }) => a.name.localeCompare(b.name, "es");

/** Q-054: quiénes trabajan en la agencia. Solo el administrador. */
export function useAgencyStaff(agencyId: number) {
  return useQuery({
    queryKey: locationKeys.staff(agencyId),
    queryFn: async () => {
      const { data, error } = await api.locations.GET("/agencies/{agencyId}/staff", { params: { path: { agencyId } } });
      if (!data) throw problemOf(error);
      return data.items;
    },
  });
}
