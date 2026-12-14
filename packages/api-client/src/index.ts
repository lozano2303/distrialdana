// Clientes de la API por módulo, con los tipos generados de 07-api/contracts. Cada módulo tiene su ruta base
// (/api/v1/security, /api/v1/notifications…), igual que en el campo "servers" de su contrato.
import createClient from "openapi-fetch";

import type { components as CatalogComponents, paths as CatalogPaths } from "./generated/catalog";
import type { components as CustomersComponents, paths as CustomersPaths } from "./generated/customers";
import type { components as ErpComponents, paths as ErpPaths } from "./generated/erp";
import type { components as FilesComponents, paths as FilesPaths } from "./generated/files";
import type { components as LocationsComponents, paths as LocationsPaths } from "./generated/locations";
import type { components as NotificationsComponents, paths as NotificationsPaths } from "./generated/notifications";
import type { components as QuotesComponents, paths as QuotesPaths } from "./generated/quotes";
import type { components as SecurityComponents, paths as SecurityPaths } from "./generated/security";

export type SecuritySchemas = SecurityComponents["schemas"];
export type NotificationsSchemas = NotificationsComponents["schemas"];
export type LocationsSchemas = LocationsComponents["schemas"];
export type CatalogSchemas = CatalogComponents["schemas"];
export type FilesSchemas = FilesComponents["schemas"];
export type CustomersSchemas = CustomersComponents["schemas"];
export type ErpSchemas = ErpComponents["schemas"];
export type QuotesSchemas = QuotesComponents["schemas"];

/** El error de la API: Problem Details con un código propio (07-api/guidelines.md). */
export interface Problem {
  type?: string;
  title: string;
  status: number;
  detail?: string;
  code: string;
  errors?: { field: string; message: string }[];
}

export function isProblem(value: unknown): value is Problem {
  return typeof value === "object" && value !== null && "code" in value && "status" in value;
}

/** El encabezado que exigen las rutas de /auth (protección CSRF de la cookie de renovación). */
export const AJAX = { "X-Requested-With": "XMLHttpRequest" } as const;

/**
 * Arma los clientes sobre un origen (vacío = el mismo de la página). {@code fetchImpl} es quien hace cada petición:
 * la web le pone el token y renueva la sesión si hace falta.
 */
export function createApi(origin = "", fetchImpl: typeof fetch = (input, init) => fetch(input, init)) {
  const make = <P extends {}>(module: string) =>
    createClient<P>({ baseUrl: `${origin}/api/v1/${module}`, credentials: "same-origin", fetch: fetchImpl });
  return {
    security: make<SecurityPaths>("security"),
    notifications: make<NotificationsPaths>("notifications"),
    locations: make<LocationsPaths>("locations"),
    catalog: make<CatalogPaths>("catalog"),
    files: make<FilesPaths>("files"),
    customers: make<CustomersPaths>("customers"),
    erp: make<ErpPaths>("erp"),
    quotes: make<QuotesPaths>("quotes"),
  };
}

export type Api = ReturnType<typeof createApi>;
