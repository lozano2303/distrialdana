/** En Android, expo-sqlite da su carpeta como ruta ("/data/user/0/…/SQLite"); expo-file-system pide una URL. */
export function fileUri(path: string): string {
  return /^[a-z]+:/i.test(path) ? path : `file://${path.startsWith("/") ? "" : "/"}${path}`;
}
