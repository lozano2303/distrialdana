// Lo que necesita el catálogo sin internet del dispositivo (ADR-009, TD-028). En la app lo cumplen expo-sqlite y
// expo-file-system (platform.ts); en las pruebas, node:sqlite y una carpeta temporal (src/test/offlineDevice.ts).

export type SqlValue = string | number | null;

/** Lo que se usa de una base SQLite: es un pedazo de SQLiteDatabase de expo-sqlite. */
export interface CatalogDb {
  execAsync(source: string): Promise<void>;
  runAsync(source: string, ...params: SqlValue[]): Promise<unknown>;
  getAllAsync<T>(source: string, ...params: SqlValue[]): Promise<T[]>;
  getFirstAsync<T>(source: string, ...params: SqlValue[]): Promise<T | null>;
  withTransactionAsync(task: () => Promise<void>): Promise<void>;
  closeAsync(): Promise<void>;
}

/** Los archivos de base del catálogo, por nombre (catalog.db y catalog-next.db). */
export interface CatalogFiles {
  exists(name: string): boolean;
  /** Abre (o crea) la base. */
  open(name: string): Promise<CatalogDb>;
  /** Copia una base cerrada. */
  copy(from: string, to: string): void;
  /** Pone {@code from} en el lugar de {@code to}, que se borra si existe. Las dos van cerradas. */
  replace(from: string, to: string): void;
  remove(name: string): void;
  /** Lo que ocupa en bytes; 0 si no existe. */
  size(name: string): number;
}

/** Las imágenes del catálogo en el dispositivo, una por archivo de la API. */
export interface ImageStore {
  /** Baja la imagen y la deja guardada con ese id, reemplazando la que hubiera. */
  save(fileId: string, url: string): Promise<void>;
  remove(fileId: string): void;
  /** La dirección local para mostrarla. */
  uri(fileId: string): string;
  /** Lo que ocupan todas, en bytes. */
  size(): number;
}

/** El dispositivo: la base y las imágenes. */
export interface OfflineDevice {
  files: CatalogFiles;
  images: ImageStore;
}
