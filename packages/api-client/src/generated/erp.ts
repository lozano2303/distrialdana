// Generado desde distrialdana-docs/07-api/contracts/11-erp-integration.yaml con scripts/generate.mjs. No editar a mano.

export interface paths {
    "/imports": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Listar importaciones
         * @description Las más nuevas primero. 400 invalid_page si page o size no sirven.
         */
        get: operations["listErpImports"];
        put?: never;
        /**
         * Importar un reporte del ERP
         * @description El archivo (.xlsx) se sube antes en /api/v1/files/uploads con la categoría erp_report. La
         *     importación corre en el worker: la respuesta es 202 con la importación en received, y el
         *     resultado se consulta después en GET /imports/{importId}. Columnas y reglas de cada reporte:
         *     ../../06-data/erp-reports.md.
         *
         *     Errores:
         *     - 409 already_imported: ese mismo archivo (mismo SHA-256) ya se importó con ese tipo y no
         *       fue rechazado. El detalle trae el identificador de la importación anterior.
         *     - 422 file_not_usable: el archivo no existe, no es de la categoría erp_report o ya se usó.
         *     - 422 report_type_not_available: ese tipo de reporte todavía no se puede importar. Hoy solo
         *       customers_master.
         *     - 422 invalid_cutoff_date: la fecha de corte es futura.
         *     - 400 validation_error: falta reportType o fileId.
         */
        post: operations["startErpImport"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/imports/latest": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Última importación buena de cada tipo
         * @description Con su fecha de corte. Sirve para el aviso de datos viejos de mercadeo.
         */
        get: operations["getLatestErpImports"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/imports/{importId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Ver el resultado de una importación
         * @description 404 import_not_found si no existe.
         */
        get: operations["getErpImport"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/imports/{importId}/issues": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Inconsistencias de una importación
         * @description Primero las de todo el archivo y después por número de fila. 404 import_not_found si la
         *     importación no existe; 400 invalid_page si page o size no sirven.
         */
        get: operations["listErpImportIssues"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/sales": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Ventas importadas
         * @description Ya traducidas a cliente y presentación de la plataforma. Las usa mercadeo para armar rutas.
         */
        get: operations["listSales"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/webhooks": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Recibir un aviso del ERP
         * @description Solo si el ERP tiene webhooks (por confirmar). Acepta solo avisos con la firma o la llave del
         *     ERP. El mismo aviso no se procesa dos veces.
         */
        post: operations["receiveErpWebhook"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
}
export type webhooks = Record<string, never>;
export interface components {
    schemas: {
        /** @enum {string} */
        ReportType: "customers_master" | "sales" | "current_routes" | "products_master" | "stock";
        /** @enum {string} */
        ImportStatus: "received" | "processing" | "completed" | "completed_with_issues" | "failed" | "rejected";
        Import: {
            importId: components["schemas"]["Uuid"];
            reportType: components["schemas"]["ReportType"];
            /** @enum {string} */
            source: "file_upload" | "api" | "webhook";
            status: components["schemas"]["ImportStatus"];
            /** @description Nombre con el que se subió el archivo. Null si llegó por API o webhook. */
            fileName?: string | null;
            cutoffDate?: components["schemas"]["Date"] | null;
            rowsRead: number;
            rowsLoaded: number;
            rowsWithErrors: number;
            rowsWithWarnings: number;
            /** @description Por qué se rechazó o falló, sin datos de las filas. Por ejemplo, las columnas que faltan. */
            failureReason?: string | null;
            finishedAt?: components["schemas"]["Timestamp"] | null;
            createdAt: components["schemas"]["Timestamp"];
        };
        Issue: {
            rowNumber?: number | null;
            /** @enum {string} */
            severity: "error" | "warning";
            field?: string | null;
            /** @example El cliente de esta fila no tiene agencia. */
            detail: string;
        };
        Sale: {
            customerId: components["schemas"]["Uuid"];
            presentationId?: components["schemas"]["Uuid"] | null;
            soldOn: components["schemas"]["Date"];
            boxes: number;
            amount?: components["schemas"]["Money"] | null;
        };
        /**
         * Format: uuid
         * @description UUID v7. Nunca una llave interna.
         * @example 0193a2f4-7c1e-7b3a-9f10-2b4c6d8e0a12
         */
        Uuid: string;
        /**
         * Format: date
         * @example 2026-11-23
         */
        Date: string;
        /**
         * Format: date-time
         * @description ISO 8601 en UTC, con Z.
         * @example 2026-11-20T14:42:00Z
         */
        Timestamp: string;
        PageInfo: {
            number: number;
            size: number;
            totalElements: number;
            totalPages: number;
        };
        /** @description Error en formato Problem Details (RFC 9457), con application/problem+json. */
        Problem: {
            /**
             * Format: uri
             * @example https://example.com/problems/stock-not-available
             */
            type: string;
            /**
             * @description En español, para mostrar.
             * @example No hay cajas suficientes
             */
            title: string;
            /** @example 409 */
            status: number;
            /**
             * @description En español. Nunca la traza del error.
             * @example De esta presentación quedan 3 cajas disponibles.
             */
            detail?: string;
            /** @example /api/v1/quotes/carts/me/items */
            instance?: string;
            /**
             * @description Código propio en inglés y snake_case.
             * @example stock_not_available
             */
            code: string;
            /** @example 8f1c2a7e4b9d */
            traceId?: string;
            /** @description Solo en errores de validación. */
            errors?: {
                /** @example email */
                field: string;
                /** @example El correo no es válido. */
                message: string;
            }[];
        };
        /**
         * @description Pesos colombianos como texto con dos decimales, para no perder precisión.
         * @example 550000.00
         */
        Money: string;
    };
    responses: {
        /** @description La petición está mal formada. */
        BadRequest: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description El rol no tiene permiso. */
        Forbidden: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description Choca con el estado actual. */
        Conflict: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description Los datos no cumplen una regla del negocio. */
        UnprocessableEntity: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description No existe, o no es de quien pregunta. */
        NotFound: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description No hay sesión o el token venció. */
        Unauthorized: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
    };
    parameters: {
        ImportId: components["schemas"]["Uuid"];
        Page: number;
        Size: number;
    };
    requestBodies: never;
    headers: {
        /** @description Ruta del recurso creado. */
        Location: string;
    };
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    listErpImports: {
        parameters: {
            query?: {
                reportType?: components["schemas"]["ReportType"];
                status?: components["schemas"]["ImportStatus"];
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Importaciones, las más nuevas primero. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Import"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
        };
    };
    startErpImport: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    reportType: components["schemas"]["ReportType"];
                    fileId: components["schemas"]["Uuid"];
                    /** @description Fecha de corte de los datos. Si no viene, la del día en que se sube. */
                    cutoffDate?: components["schemas"]["Date"];
                };
            };
        };
        responses: {
            /** @description Importación recibida. */
            202: {
                headers: {
                    Location: components["headers"]["Location"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Import"];
                };
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    getLatestErpImports: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Una por tipo de reporte. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: {
                            reportType: components["schemas"]["ReportType"];
                            cutoffDate?: components["schemas"]["Date"] | null;
                            /** @description true si pasa de los días configurados en mercadeo. */
                            isStale: boolean;
                        }[];
                    };
                };
            };
            403: components["responses"]["Forbidden"];
        };
    };
    getErpImport: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                importId: components["parameters"]["ImportId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Estado y conteo de filas. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Import"];
                };
            };
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    listErpImportIssues: {
        parameters: {
            query?: {
                severity?: "error" | "warning";
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
            };
            header?: never;
            path: {
                importId: components["parameters"]["ImportId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Errores y avisos por fila. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Issue"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    listSales: {
        parameters: {
            query?: {
                customerId?: components["schemas"]["Uuid"];
                from?: components["schemas"]["Date"];
                to?: components["schemas"]["Date"];
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Ventas. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Sale"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            403: components["responses"]["Forbidden"];
        };
    };
    receiveErpWebhook: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    eventId: string;
                    /** @example stock_changed */
                    eventType: string;
                };
            };
        };
        responses: {
            /** @description Aviso recibido. */
            202: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
        };
    };
}
