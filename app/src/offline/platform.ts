// El dispositivo de verdad (TD-028): la base con expo-sqlite y las imágenes con expo-file-system, las dos en
// documentos, que el sistema no borra como la caché. No va en la carpeta por defecto de expo-sqlite: en Expo Go cada
// proyecto solo puede escribir en la suya, y ahí expo-file-system no podría copiar ni mover la base. En las pruebas
// se cambia por src/test/offlineDevice.ts.
import { Directory, File, Paths } from "expo-file-system";
import { openDatabaseAsync } from "expo-sqlite";

import type { CatalogDb, OfflineDevice } from "./types";

function databases(): Directory {
  const dir = new Directory(Paths.document, "catalog-db");
  if (!dir.exists) dir.create({ intermediates: true });
  return dir;
}

function imageDir(): Directory {
  const dir = new Directory(Paths.document, "catalog-images");
  if (!dir.exists) dir.create({ intermediates: true });
  return dir;
}

const database = (name: string) => new File(databases(), name);
const image = (fileId: string) => new File(imageDir(), fileId);

export function deviceStorage(): OfflineDevice {
  return {
    files: {
      exists: (name) => database(name).exists,
      // Sin WAL: la base queda en un solo archivo, que se puede copiar y mover cerrada. La carpeta va como URL, tal
      // cual: expo-sqlite la vuelve a decodificar, y en Expo Go la carpeta del proyecto lleva %40 y %2F en el nombre.
      open: async (name) => {
        const db = await openDatabaseAsync(name, undefined, databases().uri);
        await db.execAsync("pragma journal_mode = delete");
        return db as unknown as CatalogDb;
      },
      copy: (from, to) => database(from).copySync(database(to), { overwrite: true }),
      replace: (from, to) => database(from).moveSync(database(to), { overwrite: true }),
      remove: (name) => {
        const file = database(name);
        if (file.exists) file.delete();
      },
      size: (name) => {
        const file = database(name);
        return file.exists ? file.size : 0;
      },
    },
    images: {
      save: async (fileId, url) => {
        await File.downloadFileAsync(url, image(fileId), { idempotent: true });
      },
      remove: (fileId) => {
        const file = image(fileId);
        if (file.exists) file.delete();
      },
      uri: (fileId) => image(fileId).uri,
      size: () => imageDir().size ?? 0,
    },
  };
}
