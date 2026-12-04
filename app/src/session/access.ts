// Quién usa la app de campo (12-ux-ui/navigation-map.md#matriz-de-acceso): asesores y mercaderistas. Esconder no es
// proteger: la API valida cada permiso (RNF-SEG-07); esto solo evita una app vacía para los demás.

export const SALES_ADVISOR = "sales_advisor";
export const MERCHANDISER = "merchandiser";

/** Si la cuenta puede usar la app: asesor comercial o mercaderista (HU-CAT-004 CA3). */
export function canUseFieldApp(roles: readonly string[]): boolean {
  return roles.includes(SALES_ADVISOR) || roles.includes(MERCHANDISER);
}

/** "Mi ruta" es solo del mercaderista (HU-MER-006). */
export function seesRoute(roles: readonly string[]): boolean {
  return roles.includes(MERCHANDISER);
}
