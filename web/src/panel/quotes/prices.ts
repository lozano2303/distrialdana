/** Lo que el asesor escribió en un precio, leído como pesos enteros (12-ux-ui/quote-pricing.md, P3). */
export type Parsed = { pesos: number } | { error: "missing" | "zero" | "cents" | "invalid" };

/**
 * Acepta "45000", "45.000" y "$ 45.000". Los centavos ("45000,50" o "45000.50") no van: el precio es en pesos enteros.
 */
export function parsePesos(text: string): Parsed {
  const value = text.replace(/\$|\s/g, "");
  if (value === "") return { error: "missing" };
  let digits: string | null = null;
  if (/^\d+$/.test(value)) digits = value;
  else if (/^\d{1,3}(\.\d{3})+$/.test(value)) digits = value.replace(/\./g, "");
  else if (/^\d[\d.]*[,.]\d{1,2}$/.test(value)) return { error: "cents" };
  if (digits === null) return { error: "invalid" };
  const pesos = Number(digits);
  return pesos > 0 ? { pesos } : { error: "zero" };
}

export function priceError(error: Exclude<Parsed, { pesos: number }>["error"], product: string): string {
  switch (error) {
    case "missing":
      return `Falta el precio de ${product}.`;
    case "zero":
      return `El precio de ${product} debe ser mayor que cero.`;
    case "cents":
      return `El precio de ${product} va en pesos enteros, sin centavos.`;
    case "invalid":
      return `El precio de ${product} va en números, por ejemplo 45.000.`;
  }
}
