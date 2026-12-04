// Pasa los valores en píxeles del JSON a números, que es lo que usan los estilos de React Native.

/** "16px" → 16. Otra unidad (rem, vw, clamp) es un error: React Native no la entiende. */
export function px(value: string): number {
  const match = /^(\d+(?:\.\d+)?)px$/.exec(value);
  if (!match) {
    throw new Error(`Se esperaba un valor en px y llegó "${value}"`);
  }
  return Number(match[1]);
}

/** Pasa cada valor de un grupo de tokens ("4px") a número (4). */
export function toNumbers<K extends string>(group: Record<K, string>): Record<K, number> {
  return Object.fromEntries(Object.entries<string>(group).map(([key, value]) => [key, px(value)])) as Record<K, number>;
}
