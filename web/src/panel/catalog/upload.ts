import type { FilesSchemas, Problem } from "@distrialdana/api-client";

import { api, problemOf } from "../../api/api";
import { ImageConversionError, toWebp } from "./webp";

/**
 * Convierte la imagen a WebP y la sube a archivos como catalog_image. Queda sin confirmar hasta que el catálogo la use
 * (un producto o el logo de un aliado); si nadie la usa, la limpieza nocturna la retira.
 */
export async function uploadCatalogImage(file: File): Promise<FilesSchemas["StoredFile"]> {
  const webp = await toWebp(file);
  const form = new FormData();
  form.append("file", webp, webp.name);
  form.append("category", "catalog_image");
  const { data, error } = await api.files.POST("/uploads", {
    // openapi-fetch manda el FormData tal cual: el navegador pone el límite del multipart
    body: form as unknown as { file: string; category: "catalog_image" },
    bodySerializer: (body) => body as unknown as FormData,
  });
  if (!data) throw problemOf(error);
  return data;
}

/** Lo que se le muestra a la persona si la imagen no se pudo preparar o subir. */
export function uploadProblem(error: unknown): Problem {
  return error instanceof ImageConversionError
    ? { status: 0, code: "image_conversion", title: "No pudimos preparar la imagen", detail: error.message }
    : problemOf(error);
}
