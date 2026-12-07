// Generado desde distrialdana-docs/07-api/contracts/04-locations.yaml con scripts/generate.mjs. No editar a mano.

export interface paths {
    "/departments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Departamentos
         * @description Los 33 del país, por nombre. Con Cache-Control public y max-age de un día.
         */
        get: operations["listDepartments"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/municipalities": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Buscar municipios
         * @description Busca por una parte del nombre, con o sin tildes y sin importar mayúsculas. Primero los que empiezan
         *     por lo que se buscó. Incluye qué agencia lo atiende: agencyId null es fuera de cobertura.
         *     Con Cache-Control public y max-age de 5 minutos, porque la cobertura puede cambiar.
         */
        get: operations["searchMunicipalities"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/coverage": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Cobertura de las agencias, pública
         * @description Para la página de Contacto, sin sesión: las agencias activas, la sede principal primero y luego por
         *     nombre, cada una con su municipio y los municipios que atiende, por nombre. Sale de la misma cobertura
         *     que se administra en el panel. No incluye las agencias inactivas ni nada interno.
         *     Con Cache-Control public y max-age de 5 minutos, porque la cobertura puede cambiar.
         */
        get: operations["listPublicCoverage"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/agencies": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Agencias con su cobertura
         * @description La sede principal primero, luego las activas y por nombre. El coordinador de mercadeo entra cuando exista su rol (Q-002).
         */
        get: operations["listAgencies"];
        put?: never;
        /**
         * Crear una agencia
         * @description Errores (409): agency_name_taken (el nombre ya existe, sin importar mayúsculas) y headquarters_exists (ya hay una sede principal). 422 unknown_municipality.
         */
        post: operations["createAgency"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/agencies/{agencyId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Una agencia
         * @description El ETag sale de sus datos y su cobertura; sirve para el If-Match de los cambios.
         */
        get: operations["getAgency"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        /**
         * Cambiar o desactivar una agencia
         * @description Cambia solo los campos que vienen. Una agencia no se borra, se desactiva. Errores (409):
         *     agency_name_taken; headquarters_exists (para marcar otra sede principal, primero se desmarca la actual);
         *     headquarters_inactive (la sede principal no se desactiva); agency_has_coverage (para desactivarla,
         *     primero se pasan sus municipios a otra agencia); agency_has_staff (para desactivarla, primero se pasa su
         *     personal a otra agencia o se deja sin agencia). 422 unknown_municipality.
         */
        patch: operations["updateAgency"];
        trace?: never;
    };
    "/agencies/{agencyId}/coverage": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Cambiar los municipios que atiende una agencia
         * @description Reemplaza la cobertura. Un municipio que ya atiende otra agencia pasa a esta; los que no vienen quedan
         *     fuera de cobertura. Cada municipio que cambia de agencia publica AgencyCoverageChanged, y el cambio
         *     queda en la auditoría. 409 agency_inactive: una agencia inactiva no atiende municipios.
         *     422 unknown_municipality.
         */
        put: operations["setAgencyCoverage"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/agencies/{agencyId}/staff": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Personal de una agencia
         * @description Quiénes trabajan en la agencia (Q-054), con su correo, su nombre y sus roles. A ellos les llegan los avisos
         *     de los clientes de la agencia, según su rol; quien no está en ninguna agencia los recibe de todas.
         *     Las cuentas inactivas no salen.
         */
        get: operations["listAgencyStaff"];
        /**
         * Cambiar el personal de una agencia
         * @description Reemplaza el personal. Una persona que estaba en otra agencia pasa a esta; las que no vienen quedan sin
         *     agencia. El cambio queda en la auditoría. 409 agency_inactive. 422 unknown_user: la cuenta no existe, no
         *     es interna o está inactiva.
         */
        put: operations["setAgencyStaff"];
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
        StaffMember: {
            userId: components["schemas"]["Uuid"];
            /**
             * Format: email
             * @example asesor@example.com
             */
            email: string;
            /** @description Nombre del perfil; null si todavía no lo llena. */
            name?: string | null;
            roles: string[];
        };
        Department: {
            departmentId: number;
            /** @example 41 */
            daneCode: string;
            /** @example Huila */
            name: string;
        };
        Municipality: {
            municipalityId: number;
            /** @example 41001 */
            daneCode: string;
            /** @example Neiva */
            name: string;
            /** @example Huila */
            departmentName: string;
            /** @description Agencia que lo atiende. Null si está fuera de cobertura. */
            agencyId: number | null;
            /** @description Nombre de esa agencia. Null si está fuera de cobertura. */
            agencyName: string | null;
        };
        Agency: {
            agencyId: number;
            /** @example Agencia Centro */
            name: string;
            /** @description Dónde queda la agencia. */
            municipalityId: number;
            /** @example Neiva */
            municipalityName: string;
            isHeadquarters: boolean;
            isActive: boolean;
            /** @description Municipios que atiende, por nombre. */
            coverage: components["schemas"]["Municipality"][];
        };
        /** @description Una agencia activa tal como se ve sin sesión. */
        PublicAgency: {
            agencyId: number;
            /** @example Agencia Centro */
            name: string;
            /**
             * @description Dónde queda la agencia.
             * @example Neiva
             */
            municipalityName: string;
            /** @example Huila */
            departmentName: string;
            isHeadquarters: boolean;
            /** @description Municipios que atiende, por nombre. */
            municipalities: components["schemas"]["CoveredMunicipality"][];
        };
        CoveredMunicipality: {
            municipalityId: number;
            /** @example Neiva */
            name: string;
            /** @example Huila */
            departmentName: string;
        };
        AgencyInput: {
            name: string;
            municipalityId: number;
            /** @default false */
            isHeadquarters: boolean;
        };
        /** @description Lo que no viene queda como está. */
        AgencyPatch: {
            name?: string;
            municipalityId?: number;
            isHeadquarters?: boolean;
            isActive?: boolean;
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
        PageInfo: {
            number: number;
            size: number;
            totalElements: number;
            totalPages: number;
        };
        /**
         * Format: uuid
         * @description UUID v7. Nunca una llave interna.
         * @example 0193a2f4-7c1e-7b3a-9f10-2b4c6d8e0a12
         */
        Uuid: string;
    };
    responses: {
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
        /** @description Alguien cambió el recurso antes (If-Match no coincide). */
        PreconditionFailed: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
    };
    parameters: {
        AgencyId: number;
        /** @description Opcional por ahora. El ETag de GET /agencies/{agencyId}; si la agencia cambió, 412. */
        OptionalIfMatch: string;
        Page: number;
        Size: number;
    };
    requestBodies: never;
    headers: {
        /** @description Segundos que hay que esperar. */
        RetryAfter: number;
        /** @description Ruta del recurso creado. */
        Location: string;
        /** @description Versión del recurso, para mandarla después en If-Match. */
        ETag: string;
    };
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    listDepartments: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Departamentos. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Department"][];
                    };
                };
            };
            429: components["responses"]["TooManyRequests"];
        };
    };
    searchMunicipalities: {
        parameters: {
            query?: {
                departmentId?: number;
                /** @description Hasta 80 caracteres. Los signos % y _ se buscan tal cual. */
                q?: string;
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Municipios. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Municipality"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    listPublicCoverage: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Agencias activas con su cobertura. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["PublicAgency"][];
                    };
                };
            };
            429: components["responses"]["TooManyRequests"];
        };
    };
    listAgencies: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Agencias, con su municipio, si es la sede principal y los municipios que atienden. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Agency"][];
                    };
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
        };
    };
    createAgency: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AgencyInput"];
            };
        };
        responses: {
            /** @description Agencia creada, con su ETag. */
            201: {
                headers: {
                    Location: components["headers"]["Location"];
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Agency"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    getAgency: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                agencyId: components["parameters"]["AgencyId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description La agencia. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Agency"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    updateAgency: {
        parameters: {
            query?: never;
            header?: {
                /** @description Opcional por ahora. El ETag de GET /agencies/{agencyId}; si la agencia cambió, 412. */
                "If-Match"?: components["parameters"]["OptionalIfMatch"];
            };
            path: {
                agencyId: components["parameters"]["AgencyId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["AgencyPatch"];
            };
        };
        responses: {
            /** @description Agencia actualizada, con su ETag nuevo. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Agency"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    setAgencyCoverage: {
        parameters: {
            query?: never;
            header?: {
                /** @description Opcional por ahora. El ETag de GET /agencies/{agencyId}; si la agencia cambió, 412. */
                "If-Match"?: components["parameters"]["OptionalIfMatch"];
            };
            path: {
                agencyId: components["parameters"]["AgencyId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    municipalityIds: number[];
                };
            };
        };
        responses: {
            /** @description Cobertura actualizada, con el ETag nuevo de la agencia. */
            204: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    listAgencyStaff: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                agencyId: components["parameters"]["AgencyId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description El personal, por correo. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["StaffMember"][];
                    };
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    setAgencyStaff: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                agencyId: components["parameters"]["AgencyId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    userIds: components["schemas"]["Uuid"][];
                };
            };
        };
        responses: {
            /** @description Personal actualizado. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
}
