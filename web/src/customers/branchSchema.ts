import type { CustomersSchemas } from "@distrialdana/api-client";
import { z } from "zod";

/** Una sucursal, igual en el registro, al editarla y al agregar otra. */
export const branchSchema = z.object({
  address: z.string().trim().min(1, "Escribe la dirección.").max(200, "Máximo 200 caracteres."),
  neighborhood: z.string().trim().max(60, "Máximo 60 caracteres."),
  municipalityId: z.number({ message: "Busca y elige el municipio." }).int().positive("Busca y elige el municipio."),
  municipalityName: z.string(),
  latitude: z.number().nullable(),
  longitude: z.number().nullable(),
});

export type BranchValues = z.infer<typeof branchSchema>;

export const emptyBranch = (): BranchValues => ({
  address: "",
  neighborhood: "",
  municipalityId: 0,
  municipalityName: "",
  latitude: null,
  longitude: null,
});

/** Como la recibe la API. */
export const branchInput = (branch: BranchValues): CustomersSchemas["BranchInput"] => ({
  address: branch.address,
  neighborhood: branch.neighborhood || null,
  municipalityId: branch.municipalityId,
  latitude: branch.latitude,
  longitude: branch.longitude,
});
