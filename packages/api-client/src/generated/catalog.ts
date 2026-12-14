// Generado desde distrialdana-docs/07-api/contracts/05-catalog.yaml con scripts/generate.mjs. No editar a mano.

export interface paths {
    "/lines": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Líneas con sus categorías y segmentos */
        get: operations["listLines"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/lines/showcase": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Imágenes de productos para las tarjetas de las líneas
         * @description Por cada línea activa, hasta 8 productos visibles con imagen, turnándose entre sus aliados para que no
         *     salgan todos de uno. El orden cambia cada día. Público y en caché por un día; un cambio en el panel la
         *     vacía (12-ux-ui/catalog-redesign.md#e4-las-líneas-en-el-inicio).
         */
        get: operations["listLineShowcase"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/categories": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Crear una categoría en una línea
         * @description Errores. 409 category_name_taken (en la misma línea). 422 unknown_line.
         */
        post: operations["createCategory"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/categories/{categoryId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        /**
         * Cambiar o desactivar una categoría
         * @description Cambia solo lo que viene. 409 category_name_taken.
         */
        patch: operations["updateCategory"];
        trace?: never;
    };
    "/categories/{categoryId}/segments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Crear un segmento en una categoría
         * @description 409 segment_name_taken (en la misma categoría).
         */
        post: operations["createSegment"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/segments/{segmentId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        /**
         * Cambiar o desactivar un segmento
         * @description Cambia solo lo que viene. 409 segment_name_taken.
         */
        patch: operations["updateSegment"];
        trace?: never;
    };
    "/partners": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Aliados de una línea */
        get: operations["listPartners"];
        put?: never;
        /**
         * Crear un aliado
         * @description Errores. 409 partner_name_taken o partner_code_taken. 422 unknown_line o file_not_usable
         *     (el logo se sube antes en /api/v1/files/uploads con la categoría catalog_image).
         */
        post: operations["createPartner"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/partners/{partnerId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        /**
         * Cambiar o desactivar un aliado
         * @description Cambia solo lo que viene; logoFileId null quita el logo y description null la quita. Desactivarlo esconde todos sus productos.
         *     409 partner_name_taken o partner_code_taken. 422 unknown_line o file_not_usable.
         */
        patch: operations["updatePartner"];
        trace?: never;
    };
    "/partners/{partnerId}/brands": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Agregar una marca a un aliado
         * @description 409 brand_name_taken (en el mismo aliado).
         */
        post: operations["createBrand"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/brands/{brandId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        /**
         * Cambiar o desactivar una marca
         * @description Cambia solo lo que viene. Desactivarla esconde sus productos. 409 brand_name_taken.
         */
        patch: operations["updateBrand"];
        trace?: never;
    };
    "/products": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Buscar y recorrer productos
         * @description Busca por nombre, referencia, marca, aliado, categoría, segmento o presentación, con o sin
         *     tildes y sin importar mayúsculas (HU-CAT-003). Los productos inactivos nunca salen, salvo con
         *     includeInactive (administrador).
         *     Sin `sort`, con `q` salen primero los productos cuyo nombre coincide y luego por nombre;
         *     sin `q`, por nombre. `sort` acepta `name,asc` y `name,desc`.
         *     Sin coincidencias, `items` llega vacío: el mensaje lo pone el cliente.
         */
        get: operations["searchProducts"];
        put?: never;
        /**
         * Crear un producto
         * @description Nace activo y sin presentaciones: no sale en el catálogo hasta que tenga una presentación activa.
         *     409 product_slug_taken. 422 unknown_brand o unknown_segment.
         */
        post: operations["createProduct"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/product-pages/{slug}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Detalle de un producto por su URL pública
         * @description Público. Cada presentación dice si está agotada (soldOut). Las cajas disponibles
         *     (availableBoxes) llegan con agencyId, y al personal interno también sin él, como la suma de
         *     todas las agencias.
         */
        get: operations["getProductBySlug"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/products/{productId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Detalle de un producto
         * @description Público. Cada presentación dice si está agotada (soldOut). Las cajas disponibles
         *     (availableBoxes) llegan con agencyId, y al personal interno también sin él, como la suma de
         *     todas las agencias. Con includeInactive (administrador),
         *     también el producto inactivo y sus presentaciones inactivas. El ETag es la versión del producto,
         *     que pide el If-Match de sus cambios.
         */
        get: operations["getProduct"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        /**
         * Cambiar un producto
         * @description Cambia solo lo que viene. 409 product_slug_taken. 422 unknown_brand o unknown_segment.
         */
        patch: operations["updateProduct"];
        trace?: never;
    };
    "/products/{productId}/deactivate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Desactivar un producto
         * @description Deja de salir en todos los catálogos. Publica ProductDeactivated. Si ya estaba inactivo, no hace nada.
         */
        post: operations["deactivateProduct"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/products/{productId}/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Volver a activar un producto
         * @description Vuelve a salir si el resto de su cadena está activa y tiene una presentación activa.
         */
        post: operations["activateProduct"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/products/{productId}/presentations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Agregar una presentación a un producto
         * @description A mano mientras no exista la importación del ERP, que después la actualiza por la referencia.
         *     Nace sin stock (agotada) hasta que el ERP lo traiga. Pide el If-Match del producto y le sube la versión.
         *     409 presentation_reference_taken.
         */
        post: operations["createPresentation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/presentations/{presentationId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        /**
         * Cambiar o desactivar una presentación
         * @description Cambia solo lo que viene. Pide el If-Match de su producto y le sube la versión.
         *     409 presentation_reference_taken.
         */
        patch: operations["updatePresentation"];
        trace?: never;
    };
    "/products/{productId}/images": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Agregar una imagen a un producto
         * @description El archivo se sube antes en /api/v1/files/uploads con la categoría catalog_image (WebP). Reemplazar
         *     la imagen es subir una versión nueva del mismo archivo en /files; aquí no cambia nada.
         *     409 file_already_used (el archivo ya es imagen de un producto). 422 file_not_usable o
         *     presentation_not_in_product.
         */
        post: operations["addProductImage"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/products/{productId}/images/{imageId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * Retirar una imagen de un producto
         * @description El registro se conserva para que la app de campo sepa que debe quitarla, y el archivo se retira
         *     en storage. Si ya estaba retirada, no hace nada.
         */
        delete: operations["removeProductImage"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/presentations/{presentationId}/availability": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Cajas disponibles de una presentación
         * @description Stock menos reservas vigentes de una agencia. Cero = agotada. Solo con sesión: el visitante ve
         *     únicamente si la presentación está agotada (en el detalle del producto). El cliente tiene que
         *     mandar agencyId (400 agency_required sin él); al personal interno, sin él le llega la suma de
         *     todas. Los cambios también llegan por tiempo real.
         */
        get: operations["getAvailability"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/offline/changes": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Cambios del catálogo desde la última descarga
         * @description Devuelve lo que cambió desde `since` (incluido) o, sin `since`, todo lo activo: líneas,
         *     categorías, segmentos, aliados, marcas, productos, presentaciones e imágenes. Lo desactivado
         *     o retirado sale como `remove`, para quitarlo de la tablet. Nunca lleva precios ni stock. Las
         *     imágenes se bajan con /api/v1/files/changes (ADR-009).
         *
         *     Orden: por `changedAt` y, a igual hora, por entidad e id; `after` sigue desde ahí.
         *     `serverTime` es la hora del servidor menos 2 minutos: la app guarda la de la primera página
         *     y la manda como `since` la próxima vez. Puede recibir repetidos; aplicarlos otra vez da lo mismo.
         *
         *     `data` según la entidad (todo lo de la API pública, sin precios ni stock):
         *
         *     | entity | id | data |
         *     |--------|----|------|
         *     | line | lineId | lineId, code, name, sortOrder |
         *     | category | categoryId | categoryId, lineId, name, sortOrder |
         *     | segment | segmentId | segmentId, categoryId, name, sortOrder |
         *     | partner | partnerId | partnerId, lineId, code, name, logoFileId, sortOrder |
         *     | brand | brandId | brandId, partnerId, name |
         *     | product | productId | productId, brandId, segmentId, slug, name, description |
         *     | presentation | presentationId | presentationId, productId, reference, shortName, packaging, unitsPerBox, sortOrder |
         *     | product_image | imageId | imageId, productId, presentationId, fileId, sortOrder |
         *
         *     `name` del producto es su nombre comercial o, si no tiene, el de su primera presentación.
         */
        get: operations["listCatalogChanges"];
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
        Line: {
            lineId: number;
            /** @enum {string} */
            code: "confectionery" | "food" | "cleaning";
            /** @example Confitería */
            name: string;
            categories: components["schemas"]["Category"][];
        };
        Category: {
            categoryId: number;
            name: string;
            sortOrder?: number;
            isActive: boolean;
            segments: components["schemas"]["Segment"][];
            /** @description Solo al pedir las líneas con `partnerId`. Cuántos productos visibles de ese aliado tiene la categoría (las etiquetas de la página del aliado). */
            productCount?: number;
        };
        Segment: {
            segmentId: number;
            name: string;
            sortOrder?: number;
            isActive: boolean;
        };
        CategoryInput: {
            lineId: number;
            name: string;
            /** @default 0 */
            sortOrder: number;
        };
        SegmentInput: {
            name: string;
            /** @default 0 */
            sortOrder: number;
        };
        ClassificationPatch: {
            name?: string;
            sortOrder?: number;
            isActive?: boolean;
        };
        Partner: {
            partnerId: number;
            /** @example Aliado de Ejemplo */
            name: string;
            code?: string | null;
            lineId: number;
            logoFileId?: components["schemas"]["Uuid"] | null;
            /** Format: uri */
            logoUrl?: string | null;
            /** @description Una línea sobre el aliado, para la franja de su página. Null si no tiene. */
            description?: string | null;
            isActive: boolean;
            brands: components["schemas"]["Brand"][];
        };
        PartnerInput: {
            name: string;
            lineId: number;
            code?: string;
            logoFileId?: components["schemas"]["Uuid"];
            description?: string;
        };
        PartnerPatch: {
            name?: string;
            lineId?: number;
            code?: string;
            logoFileId?: components["schemas"]["Uuid"] | null;
            /** @description null o vacía la quita. */
            description?: string | null;
            isActive?: boolean;
        };
        Brand: {
            brandId: number;
            /** @example Marca X */
            name: string;
            isActive: boolean;
        };
        ProductSummary: {
            productId: components["schemas"]["Uuid"];
            slug: string;
            /**
             * @description Nombre comercial. Si no tiene, el nombre abreviado de su primera presentación (por confirmar, Q-033).
             * @example Galletas de avena Marca X
             */
            name: string;
            brandName: string;
            partnerName: string;
            /** @example Dulces */
            categoryName: string;
            /** @example Gomitas */
            segmentName: string;
            /** Format: uri */
            mainImageUrl?: string | null;
            /** @description La presentación de la imagen principal; null si es una imagen del producto en general o no hay. */
            mainPresentationId: components["schemas"]["Uuid"] | null;
            /** @description Unidades por caja de la presentación de la imagen principal o, si no es de una, de la primera activa. Null sin presentaciones activas (solo con includeInactive). */
            mainUnitsPerBox: number | null;
            /** @description Las presentaciones activas, las mismas que muestra el detalle. Con más de una, la tarjeta muestra sus miniaturas y "+N" con las que faltan. */
            presentationCount: number;
            /** @description Las primeras 3 presentaciones activas con imagen propia, sin la de la imagen principal, en el orden del detalle, cada una con su imagen de menor orden. Vacío con una sola presentación. */
            presentationImages: components["schemas"]["PresentationThumbnail"][];
            /** @description true si ninguna presentación tiene cajas disponibles en agencyId o, sin él, en ninguna agencia. */
            soldOut: boolean;
            /** @description Del producto. Solo puede ser false con includeInactive. */
            isActive: boolean;
        };
        Product: {
            productId: components["schemas"]["Uuid"];
            slug: string;
            /** @description Igual que en ProductSummary. */
            name: string;
            /** @description Tal como está guardado; null si falta (Q-033). */
            commercialName?: string | null;
            description?: string | null;
            brand: components["schemas"]["Brand"];
            segmentId: number;
            isActive: boolean;
            presentations: components["schemas"]["Presentation"][];
            images: components["schemas"]["ProductImage"][];
        };
        ProductInput: {
            brandId: number;
            segmentId: number;
            commercialName?: string;
            slug: string;
            description?: string;
        };
        ProductPatch: {
            brandId?: number;
            segmentId?: number;
            /** @description null lo quita. */
            commercialName?: string | null;
            slug?: string;
            /** @description null la quita. */
            description?: string | null;
        };
        Presentation: {
            presentationId: components["schemas"]["Uuid"];
            /** @example REF-0001 */
            reference: string;
            shortName: string;
            /** @example Bolsa de 100 unidades */
            packaging?: string | null;
            unitsPerBox: number;
            sortOrder?: number;
            /** @description true si no hay cajas disponibles en agencyId o, sin él, en ninguna agencia. Siempre presente. */
            soldOut: boolean;
            /** @description Cajas disponibles en agencyId. Sin agencyId solo se incluye para el personal interno: la suma de todas. */
            availableBoxes?: number | null;
            /** @description Solo puede ser false con includeInactive. */
            isActive: boolean;
        };
        PresentationInput: {
            reference: string;
            shortName: string;
            packaging?: string;
            unitsPerBox: number;
            /** @default 0 */
            sortOrder: number;
        };
        PresentationPatch: {
            reference?: string;
            shortName?: string;
            packaging?: string | null;
            unitsPerBox?: number;
            sortOrder?: number;
            isActive?: boolean;
        };
        LineShowcase: {
            lineId: number;
            /** @enum {string} */
            code: "confectionery" | "food" | "cleaning";
            items: {
                slug: string;
                name: string;
                partnerName: string;
                /** Format: uri */
                imageUrl: string;
            }[];
        };
        PresentationThumbnail: {
            presentationId: components["schemas"]["Uuid"];
            /** Format: uri */
            url: string;
        };
        ProductImage: {
            imageId: number;
            fileId: components["schemas"]["Uuid"];
            presentationId?: components["schemas"]["Uuid"] | null;
            /** Format: uri */
            url: string;
            /** @description 0 es la imagen principal. */
            sortOrder: number;
        };
        Availability: {
            presentationId: components["schemas"]["Uuid"];
            availableBoxes: number;
            soldOut: boolean;
        };
        CatalogChange: {
            /** @enum {string} */
            entity: "line" | "category" | "segment" | "partner" | "brand" | "product" | "presentation" | "product_image";
            /** @description UUID o número, según la entidad. */
            id: string;
            /** @enum {string} */
            action: "upsert" | "remove";
            /** @description Los datos sin precios ni stock. Null en remove. */
            data?: Record<string, never> | null;
            changedAt: components["schemas"]["Timestamp"];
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
         * Format: uuid
         * @description UUID v7. Nunca una llave interna.
         * @example 0193a2f4-7c1e-7b3a-9f10-2b4c6d8e0a12
         */
        Uuid: string;
        PageInfo: {
            number: number;
            size: number;
            totalElements: number;
            totalPages: number;
        };
        /**
         * Format: date-time
         * @description ISO 8601 en UTC, con Z.
         * @example 2026-11-20T14:42:00Z
         */
        Timestamp: string;
        CursorInfo: {
            /** @description Null cuando no hay más. */
            nextCursor?: string | null;
        };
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
        ProductId: components["schemas"]["Uuid"];
        PresentationId: components["schemas"]["Uuid"];
        PartnerId: number;
        CategoryId: number;
        /**
         * @description La agencia que atiende la sucursal escogida: soldOut y availableBoxes son los de su bodega.
         *     Solo con sesión (401 sin ella). El cliente solo puede pedir la de una de sus sucursales
         *     habilitadas (403 agency_not_allowed); el personal interno, cualquiera. Sin agencyId, soldOut es
         *     que no hay cajas en ninguna agencia.
         */
        AgencyId: number;
        /** @description Muestra también lo inactivo. Solo el administrador (401 sin sesión, 403 con otro rol). */
        IncludeInactive: boolean;
        Page: number;
        Size: number;
        /** @description Campo y sentido, por ejemplo createdAt,desc. */
        Sort: string;
        /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
        IfMatch: string;
        Limit: number;
        /** @description Cursor de la página anterior. */
        After: string;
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
    listLines: {
        parameters: {
            query?: {
                /**
                 * @description Solo las categorías y segmentos con productos activos de ese aliado, y solo su línea.
                 *     Sin él, toda la clasificación activa.
                 */
                partnerId?: number;
                /** @description Muestra también lo inactivo. Solo el administrador (401 sin sesión, 403 con otro rol). */
                includeInactive?: components["parameters"]["IncludeInactive"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Confitería, comida y aseo, con su clasificación. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Line"][];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    listLineShowcase: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Las líneas en su orden, cada una con sus imágenes. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["LineShowcase"][];
                    };
                };
            };
            401: components["responses"]["Unauthorized"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    createCategory: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CategoryInput"];
            };
        };
        responses: {
            /** @description Categoría creada, sin segmentos. */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Category"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    updateCategory: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                categoryId: components["parameters"]["CategoryId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ClassificationPatch"];
            };
        };
        responses: {
            /** @description Categoría actualizada. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Category"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
        };
    };
    createSegment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                categoryId: components["parameters"]["CategoryId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["SegmentInput"];
            };
        };
        responses: {
            /** @description Segmento creado. */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Segment"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
        };
    };
    updateSegment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                segmentId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ClassificationPatch"];
            };
        };
        responses: {
            /** @description Segmento actualizado. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Segment"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
        };
    };
    listPartners: {
        parameters: {
            query?: {
                lineId?: number;
                /** @description Muestra también lo inactivo. Solo el administrador (401 sin sesión, 403 con otro rol). */
                includeInactive?: components["parameters"]["IncludeInactive"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Aliados activos con sus marcas activas (con includeInactive, todos). */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Partner"][];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    createPartner: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PartnerInput"];
            };
        };
        responses: {
            /** @description Aliado creado. */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Partner"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    updatePartner: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                partnerId: components["parameters"]["PartnerId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PartnerPatch"];
            };
        };
        responses: {
            /** @description Aliado actualizado. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Partner"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    createBrand: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                partnerId: components["parameters"]["PartnerId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    name: string;
                };
            };
        };
        responses: {
            /** @description Marca creada. */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Brand"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
        };
    };
    updateBrand: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                brandId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    name?: string;
                    isActive?: boolean;
                };
            };
        };
        responses: {
            /** @description Marca actualizada. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Brand"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
        };
    };
    searchProducts: {
        parameters: {
            query?: {
                /** @description Cada palabra tiene que estar en el producto (nombre, referencia, marca, aliado, categoría o presentación), sin importar tildes ni mayúsculas. Si nada coincide tal cual, se busca otra vez y una palabra de 4 o más letras y números también vale si se parece (trigramas), para perdonar un error de escritura. Los comodines de LIKE se buscan tal cual. */
                q?: string;
                lineId?: number;
                partnerId?: number;
                categoryId?: number;
                segmentId?: number;
                /** @description Solo los productos de esa marca. Se combina con los demás filtros; una marca de otro aliado deja la lista vacía. */
                brandId?: number;
                /**
                 * @description La agencia que atiende la sucursal escogida: soldOut y availableBoxes son los de su bodega.
                 *     Solo con sesión (401 sin ella). El cliente solo puede pedir la de una de sus sucursales
                 *     habilitadas (403 agency_not_allowed); el personal interno, cualquiera. Sin agencyId, soldOut es
                 *     que no hay cajas en ninguna agencia.
                 */
                agencyId?: components["parameters"]["AgencyId"];
                /** @description Muestra también lo inactivo. Solo el administrador (401 sin sesión, 403 con otro rol). */
                includeInactive?: components["parameters"]["IncludeInactive"];
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
                /** @description Campo y sentido, por ejemplo createdAt,desc. */
                sort?: components["parameters"]["Sort"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Productos. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["ProductSummary"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    createProduct: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ProductInput"];
            };
        };
        responses: {
            /** @description Producto creado, con su ETag. */
            201: {
                headers: {
                    Location: components["headers"]["Location"];
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Product"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    getProductBySlug: {
        parameters: {
            query?: {
                /**
                 * @description La agencia que atiende la sucursal escogida: soldOut y availableBoxes son los de su bodega.
                 *     Solo con sesión (401 sin ella). El cliente solo puede pedir la de una de sus sucursales
                 *     habilitadas (403 agency_not_allowed); el personal interno, cualquiera. Sin agencyId, soldOut es
                 *     que no hay cajas en ninguna agencia.
                 */
                agencyId?: components["parameters"]["AgencyId"];
            };
            header?: never;
            path: {
                slug: string;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Producto con sus presentaciones. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Product"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    getProduct: {
        parameters: {
            query?: {
                /**
                 * @description La agencia que atiende la sucursal escogida: soldOut y availableBoxes son los de su bodega.
                 *     Solo con sesión (401 sin ella). El cliente solo puede pedir la de una de sus sucursales
                 *     habilitadas (403 agency_not_allowed); el personal interno, cualquiera. Sin agencyId, soldOut es
                 *     que no hay cajas en ninguna agencia.
                 */
                agencyId?: components["parameters"]["AgencyId"];
                /** @description Muestra también lo inactivo. Solo el administrador (401 sin sesión, 403 con otro rol). */
                includeInactive?: components["parameters"]["IncludeInactive"];
            };
            header?: never;
            path: {
                productId: components["parameters"]["ProductId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Producto con sus presentaciones. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Product"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    updateProduct: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                productId: components["parameters"]["ProductId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ProductPatch"];
            };
        };
        responses: {
            /** @description Producto actualizado, con su ETag nuevo. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Product"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            422: components["responses"]["UnprocessableEntity"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    deactivateProduct: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                productId: components["parameters"]["ProductId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Producto desactivado, con su ETag nuevo. */
            204: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content?: never;
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    activateProduct: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                productId: components["parameters"]["ProductId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Producto activo, con su ETag nuevo. */
            204: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content?: never;
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    createPresentation: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                productId: components["parameters"]["ProductId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PresentationInput"];
            };
        };
        responses: {
            /** @description Presentación creada; el ETag es la versión nueva del producto. */
            201: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Presentation"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    updatePresentation: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                presentationId: components["parameters"]["PresentationId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PresentationPatch"];
            };
        };
        responses: {
            /** @description Presentación actualizada; el ETag es la versión nueva del producto. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Presentation"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    addProductImage: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                productId: components["parameters"]["ProductId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    fileId: components["schemas"]["Uuid"];
                    presentationId?: components["schemas"]["Uuid"];
                    /** @default 0 */
                    sortOrder?: number;
                };
            };
        };
        responses: {
            /** @description Imagen agregada. */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ProductImage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    removeProductImage: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                productId: components["parameters"]["ProductId"];
                imageId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Imagen retirada. */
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
        };
    };
    getAvailability: {
        parameters: {
            query?: {
                /**
                 * @description La agencia que atiende la sucursal escogida: soldOut y availableBoxes son los de su bodega.
                 *     Solo con sesión (401 sin ella). El cliente solo puede pedir la de una de sus sucursales
                 *     habilitadas (403 agency_not_allowed); el personal interno, cualquiera. Sin agencyId, soldOut es
                 *     que no hay cajas en ninguna agencia.
                 */
                agencyId?: components["parameters"]["AgencyId"];
            };
            header?: never;
            path: {
                presentationId: components["parameters"]["PresentationId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Disponibilidad. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Availability"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    listCatalogChanges: {
        parameters: {
            query?: {
                since?: components["schemas"]["Timestamp"];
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
            /** @description Cambios en orden; serverTime es lo que la app guarda como su próxima fecha. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        serverTime: components["schemas"]["Timestamp"];
                        items: components["schemas"]["CatalogChange"][];
                    } & components["schemas"]["CursorInfo"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
        };
    };
}
