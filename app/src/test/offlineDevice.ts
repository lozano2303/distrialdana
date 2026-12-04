// El dispositivo del catálogo sin internet para las pruebas: SQLite de Node (node:sqlite, con FTS5) en una carpeta
// temporal, e imágenes que se "bajan" escribiendo la URL en un archivo. Así el SQL que se prueba es el de verdad.
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, readdirSync, renameSync, rmSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";

import type { CatalogDb, OfflineDevice, SqlValue } from "../offline/types";

function wrap(db: DatabaseSync): CatalogDb {
  let depth = 0;
  return {
    execAsync: async (source) => void db.exec(source),
    runAsync: async (source, ...params: SqlValue[]) => db.prepare(source).run(...params),
    getAllAsync: async <T,>(source: string, ...params: SqlValue[]) =>
      db.prepare(source).all(...params).map((row) => ({ ...row }) as T),
    getFirstAsync: async <T,>(source: string, ...params: SqlValue[]) => {
      const row = db.prepare(source).get(...params);
      return row ? ({ ...row } as T) : null;
    },
    withTransactionAsync: async (task) => {
      // Como expo-sqlite: lo que corre adentro va en la misma transacción
      if (depth > 0) return task();
      depth++;
      db.exec("begin");
      try {
        await task();
        db.exec("commit");
      } catch (error) {
        db.exec("rollback");
        throw error;
      } finally {
        depth--;
      }
    },
    closeAsync: async () => db.close(),
  };
}

export interface TestDevice extends OfflineDevice {
  dir: string;
  /** Las imágenes bajadas, para ver qué se pidió. */
  downloads: string[];
  /** Si está, la descarga de esa URL falla (sin red a mitad de camino). */
  failOn?: (url: string) => boolean;
}

export function testDevice(): TestDevice {
  const dir = mkdtempSync(join(tmpdir(), "catalog-"));
  const imageDir = join(dir, "images");
  mkdirSync(imageDir);
  const path = (name: string) => join(dir, name);
  const device: TestDevice = {
    dir,
    downloads: [],
    files: {
      exists: (name) => existsSync(path(name)),
      open: async (name) => wrap(new DatabaseSync(path(name))),
      copy: (from, to) => copyFileSync(path(from), path(to)),
      replace: (from, to) => {
        rmSync(path(to), { force: true });
        renameSync(path(from), path(to));
      },
      remove: (name) => rmSync(path(name), { force: true }),
      size: (name) => (existsSync(path(name)) ? statSync(path(name)).size : 0),
    },
    images: {
      save: async (fileId, url) => {
        if (device.failOn?.(url)) throw new TypeError("Network request failed");
        device.downloads.push(url);
        writeFileSync(join(imageDir, fileId), url);
      },
      remove: (fileId) => rmSync(join(imageDir, fileId), { force: true }),
      uri: (fileId) => `file://${join(imageDir, fileId)}`,
      size: () => readdirSync(imageDir).reduce((total, name) => total + statSync(join(imageDir, name)).size, 0),
    },
  };
  return device;
}

/** Los archivos de imagen que hay guardados. */
export function savedImages(device: TestDevice): string[] {
  return readdirSync(join(device.dir, "images")).sort();
}

let shared: TestDevice | null = null;

/** El dispositivo de la prueba en curso: la app lo encuentra igual aunque se vuelva a montar. */
export function sharedDevice(): TestDevice {
  shared ??= testDevice();
  return shared;
}

/** Cada prueba empieza con un dispositivo sin nada descargado. */
export function resetSharedDevice(): void {
  shared = null;
}
