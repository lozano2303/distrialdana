// El catálogo descargado para toda la app (HU-CAT-005): en qué va la descarga, la copia abierta para leer y la acción
// de descargar o actualizar. Con la copia lista, Catálogo y Buscar leen de ella con o sin internet
// (12-ux-ui/navigation-map.md#app-de-campo).
import { useQueryClient } from "@tanstack/react-query";
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from "react";

import { api, problemOf, tokens } from "../api/api";
import { deviceStorage } from "./platform";
import { localCatalog, type LocalCatalog } from "./read";
import { CATALOG, catalogState, syncCatalog, type CatalogServer, type CatalogState, type Change, type Progress } from "./sync";
import type { OfflineDevice } from "./types";

export { shortDate, shortDateTime } from "./dates";

const PAGE = 100;

export type DownloadState = { status: "loading" } | CatalogState | { status: "downloading"; progress: Progress | null; updatedAt: string | null };

interface OfflineCatalogApi {
  state: DownloadState;
  /** La copia para leer; null mientras no hay una descargada. */
  local: LocalCatalog | null;
  /** Cambia cada vez que la copia cambia, para que las consultas lean de nuevo. */
  version: number;
  /** Descarga la primera vez, actualiza después o sigue la que quedó a medias. */
  download(): Promise<void>;
}

const OfflineContext = createContext<OfflineCatalogApi | null>(null);

/** La API de verdad. Si se entró sin internet, primero renueva la sesión: bajar los cambios la necesita. */
const apiServer: CatalogServer = {
  async changes(since, after) {
    if (!tokens.current) await tokens.refresh();
    const { data, error } = await api.catalog.GET("/offline/changes", {
      params: { query: { since: since ?? undefined, after: after ?? undefined, limit: PAGE } },
    });
    if (!data) throw problemOf(error);
    return { items: data.items as Change[], serverTime: data.serverTime, nextCursor: data.nextCursor };
  },
  async fileChanges(since, after) {
    const { data, error } = await api.files.GET("/changes", {
      params: { query: { since, category: "catalog_image", after: after ?? undefined, limit: PAGE } },
    });
    if (!data) throw problemOf(error);
    return data;
  },
};

interface Opened {
  state: CatalogState;
  local: LocalCatalog | null;
}

/** Lee en qué va lo descargado y abre la copia en uso, si hay. */
async function openCatalog(device: OfflineDevice): Promise<Opened> {
  const state = await catalogState(device);
  const local =
    state.status !== "none" && device.files.exists(CATALOG) ? localCatalog(await device.files.open(CATALOG), device.images) : null;
  return { state, local };
}

export function OfflineCatalogProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [device] = useState<OfflineDevice>(() => deviceStorage());
  const [state, setState] = useState<DownloadState>({ status: "loading" });
  const [local, setLocal] = useState<LocalCatalog | null>(null);
  const [version, setVersion] = useState(0);
  const localRef = useRef<LocalCatalog | null>(null);

  const show = useCallback((opened: Opened) => {
    localRef.current = opened.local;
    setLocal(opened.local);
    setVersion((value) => value + 1);
    setState(opened.state);
  }, []);

  const close = useCallback(async () => {
    const opened = localRef.current;
    localRef.current = null;
    setLocal(null);
    await opened?.db.closeAsync();
  }, []);

  useEffect(() => {
    let active = true;
    void openCatalog(device).then((opened) => {
      if (active) show(opened);
      else void opened.local?.db.closeAsync();
    });
    return () => {
      active = false;
      void close();
    };
  }, [device, show, close]);

  const download = useCallback(async () => {
    const updatedAt = state.status === "ready" || state.status === "interrupted" ? state.updatedAt : null;
    setState({ status: "downloading", progress: null, updatedAt });
    try {
      await syncCatalog(device, apiServer, (progress) => setState({ status: "downloading", progress, updatedAt }), close);
    } catch {
      // Lo que quedó a medias sigue en catalog-next.db; la pantalla ofrece reintentar
    }
    await close();
    show(await openCatalog(device));
    await queryClient.invalidateQueries({ queryKey: ["catalog"] });
  }, [device, state, close, show, queryClient]);

  const value = useMemo(() => ({ state, local, version, download }), [state, local, version, download]);
  return <OfflineContext.Provider value={value}>{children}</OfflineContext.Provider>;
}

export function useOfflineCatalog(): OfflineCatalogApi {
  const context = useContext(OfflineContext);
  if (!context) throw new Error("useOfflineCatalog va dentro de OfflineCatalogProvider");
  return context;
}
