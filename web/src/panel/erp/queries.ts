import type { ErpSchemas, FilesSchemas } from "@distrialdana/api-client";
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { api, problemOf } from "../../api/api";

export type ErpImport = ErpSchemas["Import"];
export type ImportStatus = ErpSchemas["ImportStatus"];
export type ReportType = ErpSchemas["ReportType"];
export type ImportIssue = ErpSchemas["Issue"];

export const erpKeys = {
  imports: (page: number) => ["erp", "imports", page] as const,
  import: (importId: string) => ["erp", "import", importId] as const,
  issues: (importId: string, severity: string, page: number) => ["erp", "issues", importId, severity, page] as const,
};

export const REPORT_LABEL: Record<ReportType, string> = {
  customers_master: "Maestro de clientes",
  sales: "Ventas",
  current_routes: "Rutas actuales",
  products_master: "Maestro de productos",
  stock: "Inventario",
};

export const IMPORT_STATUS_LABEL: Record<ImportStatus, string> = {
  received: "En espera",
  processing: "Cargando",
  completed: "Cargada",
  completed_with_issues: "Cargada con inconsistencias",
  failed: "Falló",
  rejected: "Rechazada",
};

/** Mientras el worker no la termina, se vuelve a consultar sola. */
export function isRunning(status: ImportStatus | undefined): boolean {
  return status === "received" || status === "processing";
}

const POLL_MS = 3000;

export function useImports(page: number) {
  return useQuery({
    queryKey: erpKeys.imports(page),
    queryFn: async () => {
      const { data, error } = await api.erp.GET("/imports", { params: { query: { page, size: 20 } } });
      if (!data) throw problemOf(error);
      return data;
    },
    placeholderData: keepPreviousData,
    refetchInterval: (query) => (query.state.data?.items.some((item) => isRunning(item.status)) ? POLL_MS : false),
  });
}

export function useImport(importId: string) {
  return useQuery({
    queryKey: erpKeys.import(importId),
    queryFn: async () => {
      const { data, error } = await api.erp.GET("/imports/{importId}", { params: { path: { importId } } });
      if (!data) throw problemOf(error);
      return data;
    },
    refetchInterval: (query) => (isRunning(query.state.data?.status) ? POLL_MS : false),
  });
}

export function useImportIssues(importId: string, severity: "" | "error" | "warning", page: number, enabled: boolean) {
  return useQuery({
    queryKey: erpKeys.issues(importId, severity, page),
    queryFn: async () => {
      const { data, error } = await api.erp.GET("/imports/{importId}/issues", {
        params: { path: { importId }, query: { severity: severity || undefined, page, size: 50 } },
      });
      if (!data) throw problemOf(error);
      return data;
    },
    enabled,
    placeholderData: keepPreviousData,
  });
}

/** Sube el Excel a archivos como erp_report; la importación lo confirma al empezar. */
export async function uploadErpReport(file: File): Promise<FilesSchemas["StoredFile"]> {
  const form = new FormData();
  form.append("file", file, file.name);
  form.append("category", "erp_report");
  const { data, error } = await api.files.POST("/uploads", {
    // openapi-fetch manda el FormData tal cual: el navegador pone el límite del multipart
    body: form as unknown as { file: string; category: "erp_report" },
    bodySerializer: (body) => body as unknown as FormData,
  });
  if (!data) throw problemOf(error);
  return data;
}

/** La fecha de hoy en Colombia, como la pide la fecha de corte (AAAA-MM-DD). */
export function todayInColombia(now = new Date()): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone: "America/Bogota" }).format(now);
}
