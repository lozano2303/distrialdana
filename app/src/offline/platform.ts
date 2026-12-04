// El dispositivo de verdad (TD-028): la base con expo-sqlite en su carpeta de siempre y las imágenes con
// expo-file-system en documentos, que el sistema no borra como la caché. En las pruebas se cambia por
// src/test/offlineDevice.ts.
import { Directory, File, Paths } from "expo-file-system";
import { defaultDatabaseDirectory, openDatabaseAsync } from "expo-sqlite";

import { fileUri } from "./paths";
import type { CatalogDb, OfflineDevice } from "./types";

function databases(): Directory {
  const dir = new Directory(fileUri(defaultDatabaseDirectory as string));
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
      // Sin WAL: la base queda en un solo archivo, que se puede copiar y mover cerrada
      open: async (name) => {
        const db = await openDatabaseAsync(name);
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
