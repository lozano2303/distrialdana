import { api, problemOf } from "./api";

/**
 * La cobertura de las agencias (04-locations, GET /coverage, sin sesión). La usan Contacto, Mi negocio y el panel de
 * clientes: todas guardan la misma respuesta en la caché y cada pantalla la transforma con `select`, así ninguna se
 * encuentra con la forma que dejó otra.
 */
export const coverageQuery = {
  queryKey: ["locations", "coverage"] as const,
  queryFn: async () => {
    const { data, error } = await api.locations.GET("/coverage");
    if (!data) throw problemOf(error);
    return data.items;
  },
  staleTime: 5 * 60_000,
};

export type CoverageAgency = Awaited<ReturnType<typeof coverageQuery.queryFn>>[number];
