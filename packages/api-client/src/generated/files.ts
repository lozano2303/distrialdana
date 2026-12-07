// Generado desde distrialdana-docs/07-api/contracts/02-storage.yaml con scripts/generate.mjs. No editar a mano.

export interface paths {
    "/uploads": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Subir un archivo
         * @description Valida el tipo real del archivo por su contenido (no por la extensión) y su tamaño según la
         *     categoría (TD-013). catalog_image y erp_report solo los sube admin; resume y pqrsf_attachment,
         *     cualquier cuenta con sesión (para entrar el correo ya está verificado); purchase_order_document lo
         *     genera la plataforma y no se sube. Nunca se aceptan ZIP. Máximo 30 subidas por usuario por hora.
         *     Errores (422): unknown_category, empty_file, unsupported_file_type. 413 file_too_large.
         */
        post: operations["uploadFile"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/{fileId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Ver los datos de un archivo
         * @description Las imágenes del catálogo las ve cualquier cuenta con sesión. Un documento privado solo lo ven quien lo subió y los roles de su categoría; para los demás responde 404, como si no existiera.
         */
        get: operations["getFile"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/{fileId}/versions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Historial de versiones de un archivo */
        get: operations["listFileVersions"];
        put?: never;
        /**
         * Reemplazar un archivo con una versión nueva
         * @description La versión anterior se conserva: su contenido se borra cuando vence el plazo de la categoría
         *     (45 días para las imágenes). Queda en el registro de cambios y publica FileVersionCreated.
         *     Sin If-Match responde 428; con una versión vieja, 412. 409 file_removed si el archivo ya se retiró.
         */
        post: operations["replaceFile"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/{fileId}/download-link": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Pedir un enlace de descarga
         * @description Para archivos privados: devuelve un enlace firmado que vence en 5 minutos y baja el archivo con su
         *     nombre original. Solo lo recibe quien puede ver el archivo (RNF-PRI-04). 409 file_is_public para las
         *     imágenes del catálogo, que se ven por su publicUrl. Si el contenido ya se borró por su plazo, 410.
         */
        post: operations["createDownloadLink"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/changes": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Cambios de archivos desde una fecha
         * @description Lo usa la app de campo para actualizar el catálogo sin internet: devuelve los archivos públicos
         *     creados, reemplazados o retirados desde la fecha dada, con su huella, para bajar solo lo nuevo.
         *     Los documentos privados nunca salen aquí.
         */
        get: operations["listFileChanges"];
        put?: never;
        post?: never;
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
        /**
         * @description Tipos y tamaño máximo (TD-013): catalog_image, WebP de 2 MB; resume, PDF de 5 MB;
         *     pqrsf_attachment, PDF, JPG o PNG de 5 MB; purchase_order_document, PDF de 5 MB;
         *     erp_report, Excel (.xlsx) de 20 MB (Q-035, ADR-020).
         * @enum {string}
         */
        FileCategory: "catalog_image" | "purchase_order_document" | "resume" | "pqrsf_attachment" | "erp_report";
        StoredFile: {
            fileId: components["schemas"]["Uuid"];
            category: components["schemas"]["FileCategory"];
            /**
             * @description Solo para mostrar: sin carpetas ni caracteres de control.
             * @example catalogo-galletas.webp
             */
            originalName: string;
            /** @description false mientras el módulo dueño no lo confirme. */
            attached: boolean;
            currentVersion?: components["schemas"]["FileVersion"];
            /**
             * Format: uri
             * @description Solo en catalog_image. Pasa por la CDN y cambia con cada versión.
             */
            publicUrl?: string | null;
            removedAt?: components["schemas"]["Timestamp"] | null;
            createdAt: components["schemas"]["Timestamp"];
        };
        FileVersion: {
            versionNumber: number;
            /**
             * @description Detectado por el contenido.
             * @example image/webp
             */
            mediaType: string;
            sizeBytes: number;
            /** @description SHA-256 del contenido. */
            contentHash: string;
            /** @description false si el contenido ya se borró por su plazo. */
            contentAvailable: boolean;
            createdAt: components["schemas"]["Timestamp"];
        };
        FileChange: {
            fileId: components["schemas"]["Uuid"];
            /** @enum {string} */
            action: "created" | "replaced" | "removed";
            /** @description Null en removed. */
            versionNumber?: number | null;
            contentHash?: string | null;
            /** Format: uri */
            publicUrl?: string | null;
            changedAt: components["schemas"]["Timestamp"];
        };
        /**
         * Format: uuid
         * @description UUID v7. Nunca una llave interna.
         * @example 0193a2f4-7c1e-7b3a-9f10-2b4c6d8e0a12
         */
        Uuid: string;
        /**
         * Format: date-time
         * @description ISO 8601 en UTC, con Z.
         * @example 2026-11-20T14:42:00Z
         */
        Timestamp: string;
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
        CursorInfo: {
            /** @description Null cuando no hay más. */
            nextCursor?: string | null;
        };
    };
    responses: {
        /** @description El archivo supera el tamaño máximo de su categoría (TD-013), o los 20 MB de cualquier subida. Código file_too_large. */
        PayloadTooLarge: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description El registro existe, pero el contenido ya se borró por su plazo de retención. Código content_purged. */
        ContentPurged: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description La petición está mal formada. */
        BadRequest: {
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
        /** @description El rol no tiene permiso. */
        Forbidden: {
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
        /** @description Se superó un límite. */
        TooManyRequests: {
            headers: {
                "Retry-After": components["headers"]["RetryAfter"];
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
        /** @description Choca con el estado actual. */
        Conflict: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description Alguien cambió el recurso antes (If-Match no coincide). */
        PreconditionFailed: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description Falta el If-Match en una ruta que lo exige (precondition_required). */
        PreconditionRequired: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
    };
    parameters: {
        FileId: components["schemas"]["Uuid"];
        /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
        IfMatch: string;
        Limit: number;
        /** @description Cursor de la página anterior. */
        After: string;
    };
    requestBodies: never;
    headers: {
        /** @description Ruta del recurso creado. */
        Location: string;
        /** @description Versión del recurso, para mandarla después en If-Match. */
        ETag: string;
        /** @description Segundos que hay que esperar. */
        RetryAfter: number;
    };
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    uploadFile: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                    category: components["schemas"]["FileCategory"];
                };
            };
        };
        responses: {
            /** @description Archivo guardado, todavía sin confirmar por su módulo dueño. Con su ETag. */
            201: {
                headers: {
                    Location: components["headers"]["Location"];
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["StoredFile"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            413: components["responses"]["PayloadTooLarge"];
            422: components["responses"]["UnprocessableEntity"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    getFile: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                fileId: components["parameters"]["FileId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Datos del archivo y su versión vigente. El ETag cambia con cada versión. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["StoredFile"];
                };
            };
            401: components["responses"]["Unauthorized"];
            404: components["responses"]["NotFound"];
        };
    };
    listFileVersions: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                fileId: components["parameters"]["FileId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Versiones, la más nueva primero. Las que ya no tienen contenido lo indican. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["FileVersion"][];
                    };
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    replaceFile: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                fileId: components["parameters"]["FileId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "multipart/form-data": {
                    /** Format: binary */
                    file: string;
                };
            };
        };
        responses: {
            /** @description El archivo con su versión nueva y su ETag nuevo. */
            201: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["StoredFile"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            413: components["responses"]["PayloadTooLarge"];
            422: components["responses"]["UnprocessableEntity"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    createDownloadLink: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                fileId: components["parameters"]["FileId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Enlace firmado. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        /** Format: uri */
                        url: string;
                        expiresAt: components["schemas"]["Timestamp"];
                    };
                };
            };
            401: components["responses"]["Unauthorized"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            410: components["responses"]["ContentPurged"];
        };
    };
    listFileChanges: {
        parameters: {
            query: {
                since: components["schemas"]["Timestamp"];
                category?: components["schemas"]["FileCategory"];
                limit?: components["parameters"]["Limit"];
                /** @description Cursor de la página anterior. */
                after?: components["parameters"]["After"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Cambios en orden, del más viejo al más nuevo. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["FileChange"][];
                    } & components["schemas"]["CursorInfo"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
        };
    };
}
