// Bajar el catálogo (HU-CAT-005, ADR-009). La copia en uso (catalog.db) no se toca: se copia a catalog-next.db, ahí
// se aplican los cambios por páginas y se bajan las imágenes, y al final la nueva toma su lugar. El cursor queda
// guardado en catalog-next.db después de cada página: si se corta, se sigue desde ahí.
import type { FilesSchemas } from "@distrialdana/api-client";

import { VISIBLE } from "./read";
import { applyChanges, ensureSchema, getMeta, rebuildSearch, setMeta, type Change } from "./store";
import type { CatalogDb, OfflineDevice } from "./types";

export type { Change } from "./store";
export type FileChange = FilesSchemas["FileChange"];

export const CATALOG = "catalog.db";
export const NEXT = "catalog-next.db";
/** Antes de la primera descarga, las imágenes se piden desde aquí: todas. */
const BEGINNING = "1970-01-01T00:00:00Z";

/** Lo que se le pide a la API. */
export interface CatalogServer {
  changes(since: string | null, after: string | null): Promise<{ items: Change[]; serverTime: string; nextCursor?: string | null }>;
  fileChanges(since: string, after: string | null): Promise<{ items: FileChange[]; nextCursor?: string | null }>;
}

export type Progress = { step: "data"; done: number } | { step: "images"; done: number; total: number };

export type CatalogState =
  | { status: "none" }
  /** Una descarga quedó a medias; {@code updatedAt} es la del catálogo que sigue en uso, si hay. */
  | { status: "interrupted"; updatedAt: string | null }
  /** {@code missingImages}: las que fallaron en la última descarga; se piden otra vez al actualizar. */
  | { status: "ready"; updatedAt: string; products: number; bytes: number; missingImages: number };

/** En qué va lo que hay en el dispositivo, sin abrir la red. */
export async function catalogState({ files, images }: OfflineDevice): Promise<CatalogState> {
  const updatedAt = files.exists(CATALOG) ? await withDb(files, CATALOG, (db) => getMeta(db, "updatedAt")) : null;
  if (files.exists(NEXT)) return { status: "interrupted", updatedAt };
  if (!updatedAt) return { status: "none" };
  const { products, missingImages } = await withDb(files, CATALOG, async (db) => {
    const row = await db.getFirstAsync<{ total: number }>(`select count(*) as total from (${VISIBLE}) v`);
    return { products: row?.total ?? 0, missingImages: Number((await getMeta(db, "missingImages")) ?? 0) };
  });
  return { status: "ready", updatedAt, products, bytes: files.size(CATALOG) + images.size(), missingImages };
}

async function withDb<T>(files: OfflineDevice["files"], name: string, task: (db: CatalogDb) => Promise<T>): Promise<T> {
  const db = await files.open(name);
  try {
    return await task(db);
  } finally {
    await db.closeAsync();
  }
}

/**
 * Baja lo que cambió y deja la copia nueva en uso. Si falla, la anterior sigue igual y la próxima vez se sigue desde
 * donde quedó. {@code beforeSwap} cierra la copia que la app tiene abierta antes de reemplazarla.
 */
export async function syncCatalog(
  device: OfflineDevice,
  server: CatalogServer,
  onProgress: (progress: Progress) => void = () => undefined,
  beforeSwap: () => Promise<void> = async () => undefined,
): Promise<void> {
  const { files } = device;
  const db = await startOrResume(files);
  try {
    await downloadData(db, server, onProgress);
    await downloadImages(db, device, server, onProgress);
    await db.withTransactionAsync(async () => {
      await setMeta(db, "since", await getMeta(db, "run.serverTime"));
      await setMeta(db, "fileSince", await getMeta(db, "run.serverTime"));
      await setMeta(db, "updatedAt", new Date().toISOString());
      for (const key of ["run.since", "run.fileSince", "run.cursor", "run.fileCursor", "run.serverTime", "run.phase"]) {
        await setMeta(db, key, null);
      }
    });
  } finally {
    await db.closeAsync();
  }
  await beforeSwap();
  files.replace(NEXT, CATALOG);
}

/** Abre la descarga a medias o empieza una desde la copia en uso. */
async function startOrResume(files: OfflineDevice["files"]): Promise<CatalogDb> {
  if (files.exists(NEXT)) {
    const db = await files.open(NEXT);
    // Sin "run.phase", se cortó mientras se copiaba: no sirve
    if (await getMeta(db, "run.phase").catch(() => null)) return db;
    await db.closeAsync();
    files.remove(NEXT);
  }
  if (files.exists(CATALOG)) files.copy(CATALOG, NEXT);
  const db = await files.open(NEXT);
  await ensureSchema(db);
  await db.withTransactionAsync(async () => {
    await setMeta(db, "run.since", await getMeta(db, "since"));
    await setMeta(db, "run.fileSince", (await getMeta(db, "fileSince")) ?? BEGINNING);
    await setMeta(db, "run.phase", "data");
  });
  return db;
}

async function downloadData(db: CatalogDb, server: CatalogServer, onProgress: (progress: Progress) => void) {
  if ((await getMeta(db, "run.phase")) !== "data") return;
  const since = await getMeta(db, "run.since");
  let after = await getMeta(db, "run.cursor");
  let done = 0;
  do {
    const page = await server.changes(since, after);
    after = page.nextCursor ?? null;
    await db.withTransactionAsync(async () => {
      await applyChanges(db, page.items);
      // La hora de la primera página es la que sirve como próximo since: lo de después puede llegar repetido
      if (!(await getMeta(db, "run.serverTime"))) await setMeta(db, "run.serverTime", page.serverTime);
      await setMeta(db, "run.cursor", after);
      if (!after) {
        await rebuildSearch(db);
        await setMeta(db, "run.phase", "files");
      }
    });
    done += page.items.length;
    onProgress({ step: "data", done });
  } while (after);
}

async function downloadImages(
  db: CatalogDb,
  { images }: OfflineDevice,
  server: CatalogServer,
  onProgress: (progress: Progress) => void,
) {
  if ((await getMeta(db, "run.phase")) === "files") {
    const since = (await getMeta(db, "run.fileSince")) ?? BEGINNING;
    let after = await getMeta(db, "run.fileCursor");
    do {
      const page = await server.fileChanges(since, after);
      after = page.nextCursor ?? null;
      await db.withTransactionAsync(async () => {
        for (const change of page.items) {
          if (change.action === "removed" || !change.contentHash || !change.publicUrl) {
            await db.runAsync("delete from file where file_id = ?", change.fileId);
          } else {
            await db.runAsync(
              "insert or replace into file (file_id, hash, url) values (?, ?, ?)",
              change.fileId,
              change.contentHash,
              change.publicUrl,
            );
          }
        }
        await setMeta(db, "run.fileCursor", after);
        if (!after) await setMeta(db, "run.phase", "images");
      });
    } while (after);
  }

  // Solo lo que el catálogo usa: las imágenes de productos y los logos. Lo demás se borra del dispositivo
  const referenced = await db.getAllAsync<{ file_id: string; hash: string; url: string }>(`
    select f.file_id, f.hash, f.url from file f
    where f.file_id in (select file_id from product_image union select logo_file_id from partner)
    order by f.file_id`);
  const stale = await db.getAllAsync<{ file_id: string }>(`
    select file_id from local_image
    where file_id not in (select f.file_id from file f
                          where f.file_id in (select file_id from product_image union select logo_file_id from partner))`);
  for (const { file_id } of stale) {
    images.remove(file_id);
    await db.runAsync("delete from local_image where file_id = ?", file_id);
  }
  const saved = new Map(
    (await db.getAllAsync<{ file_id: string; hash: string }>("select file_id, hash from local_image")).map((row) => [
      row.file_id,
      row.hash,
    ]),
  );
  const total = referenced.length;
  let done = 0;
  let missing = 0;
  for (const image of referenced) {
    if (saved.get(image.file_id) !== image.hash) {
      try {
        await images.save(image.file_id, image.url);
        // Cada imagen queda anotada apenas se baja: la próxima vez no se pide otra vez
        await db.runAsync("insert or replace into local_image (file_id, hash) values (?, ?)", image.file_id, image.hash);
      } catch {
        // Una imagen que no baja no deja a la persona sin catálogo: se cuenta y se pide en la próxima (ADR-009)
        missing++;
      }
    }
    done++;
    onProgress({ step: "images", done, total });
  }
  await setMeta(db, "missingImages", String(missing));
}
