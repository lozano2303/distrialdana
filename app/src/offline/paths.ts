// expo-file-system trabaja con URL (file:///…) y expo-sqlite con rutas (/data/…): aquí se pasa de una a la otra.

/** Una ruta como URL; una URL queda igual. */
export function fileUri(path: string): string {
  return /^[a-z]+:/i.test(path) ? path : `file://${path.startsWith("/") ? "" : "/"}${path}`;
}

/** Una URL file:// como ruta, para expo-sqlite; una ruta queda igual. */
export function filePath(uri: string): string {
  return uri.startsWith("file://") ? decodeURIComponent(uri.slice("file://".length)) : uri;
}
