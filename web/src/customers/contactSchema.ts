import { z } from "zod";

/** El teléfono y el correo del negocio: los mismos en el registro y al cambiarlos después. */
export const contactFields = {
  phone: z
    .string()
    .trim()
    .regex(/^\+?[0-9 ]{7,30}$/, "El teléfono no es válido. Escríbelo solo con números."),
  email: z.email("El correo no es válido.").max(254, "Máximo 254 caracteres."),
};

export const contactSchema = z.object(contactFields);
export type ContactValues = z.infer<typeof contactSchema>;
