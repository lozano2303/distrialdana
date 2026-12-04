// Fechas cortas en la hora del dispositivo, sin depender de Intl.
const MONTHS = ["ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic"];

/** "4 dic", como en 12-ux-ui/navigation-map.md. */
export function shortDate(iso: string): string {
  const date = new Date(iso);
  return `${date.getDate()} ${MONTHS[date.getMonth()]}`;
}

/** "4 dic, 6:10 a. m." */
export function shortDateTime(iso: string): string {
  const date = new Date(iso);
  const hours = date.getHours();
  const minutes = String(date.getMinutes()).padStart(2, "0");
  return `${shortDate(iso)}, ${hours % 12 || 12}:${minutes} ${hours < 12 ? "a. m." : "p. m."}`;
}
