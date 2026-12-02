// La API solo guarda imágenes del catálogo en WebP de máximo 2 MB (TD-013). Aquí el navegador convierte lo que se sube
// (PNG, JPG o WebP) y lo deja de máximo 700 × 700, el tamaño de la herramienta de imágenes, sin estirar lo pequeño.

const MAX_SIDE = 700;
const MAX_BYTES = 2 * 1024 * 1024;
const QUALITIES = [0.9, 0.8, 0.7, 0.6];

export class ImageConversionError extends Error {}

function encode(canvas: HTMLCanvasElement, quality: number): Promise<Blob | null> {
  return new Promise((resolve) => canvas.toBlob(resolve, "image/webp", quality));
}

/** Convierte la imagen a WebP. Si el navegador no sabe hacerlo o queda muy pesada, lanza ImageConversionError. */
export async function toWebp(file: File): Promise<File> {
  let bitmap: ImageBitmap;
  try {
    bitmap = await createImageBitmap(file);
  } catch {
    throw new ImageConversionError("No pudimos leer la imagen. Usa un PNG, JPG o WebP.");
  }
  const scale = Math.min(1, MAX_SIDE / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(bitmap.width * scale);
  canvas.height = Math.round(bitmap.height * scale);
  const context = canvas.getContext("2d");
  if (!context) throw new ImageConversionError("Este navegador no puede preparar la imagen.");
  context.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  bitmap.close();

  const name = file.name.replace(/\.[^.]+$/, "") + ".webp";
  for (const quality of QUALITIES) {
    const blob = await encode(canvas, quality);
    // Un navegador sin WebP devuelve PNG: mejor decirlo que subir algo que la API rechaza
    if (!blob || blob.type !== "image/webp") throw new ImageConversionError("Este navegador no puede convertir a WebP. Prueba con Chrome, Edge o Firefox.");
    if (blob.size <= MAX_BYTES) return new File([blob], name, { type: "image/webp" });
  }
  throw new ImageConversionError("La imagen sigue pesando más de 2 MB después de convertirla. Prueba con una más pequeña.");
}
