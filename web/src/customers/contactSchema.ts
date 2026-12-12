import { z } from "zod";

/** El teléfono y el correo del negocio: los mismos en el registro y al cambiarlos después. */
export const contactFields = {
  phone: z
    .string()
    .trim()
    .regex(/^\+?[0-9 ]{7,30}$/, "El teléfono no es válido. Escríbelo solo con números."),
  email: z.email("El correo no es válido.").max(254, "Máximo 254 caracteres."),
};

/** La razón social y el nombre del negocio, también iguales en las dos partes. */
export const nameFields = {
  legalName: z.string().trim().min(1, "Escribe la razón social o tu nombre completo.").max(150, "Máximo 150 caracteres."),
  businessName: z.string().trim().min(1, "Escribe el nombre del negocio.").max(150, "Máximo 150 caracteres."),
};

export const businessInfoSchema = z.object({ ...nameFields, ...contactFields });
export type BusinessInfoValues = z.infer<typeof businessInfoSchema>;
