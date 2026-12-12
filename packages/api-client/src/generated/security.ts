// Generado desde distrialdana-docs/07-api/contracts/01-security.yaml con scripts/generate.mjs. No editar a mano.

export interface paths {
    "/auth/register": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Registrarse
         * @description Crea la cuenta en pending_activation y envía un código al correo. Si el correo ya existe,
         *     responde igual (202) y al correo llega un aviso: así no se revela qué correos existen.
         */
        post: operations["register"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/activate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Activar la cuenta con el código */
        post: operations["activateAccount"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/codes/resend": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Reenviar un código de verificación
         * @description Invalida el código anterior. Responde 202 siempre.
         */
        post: operations["resendCode"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/login": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Iniciar sesión con correo y contraseña */
        post: operations["login"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/google": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Iniciar sesión con Google
         * @description La web o la app envían el token de identidad que les dio Google. La API valida firma, emisor,
         *     audiencia, vencimiento y correo verificado. Si el correo no tiene cuenta, responde 403
         *     policy_acceptance_required sin guardar nada; al reenviar el mismo token con acceptedDocumentIds
         *     crea la cuenta y abre la sesión.
         */
        post: operations["loginWithGoogle"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/refresh": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Renovar el token de acceso
         * @description Entrega un token de acceso nuevo y un token de renovación nuevo; el anterior deja de servir.
         *     Si llega un token ya cambiado, se revoca la sesión completa (refresh_token_reuse).
         */
        post: operations["refreshSession"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/logout": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** Cerrar la sesión actual */
        post: operations["logout"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/password-reset": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Pedir un código para cambiar la contraseña
         * @description Responde 202 siempre, exista o no el correo.
         */
        post: operations["requestPasswordReset"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/password-reset/confirm": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Cambiar la contraseña con el código
         * @description Cierra todas las sesiones. Primero se revisa el código (invalid_code) y solo si es correcto, que la contraseña no se repita (password_recently_used, que no gasta el código).
         */
        post: operations["confirmPasswordReset"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/reauthenticate": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Confirmar la contraseña otra vez
         * @description Devuelve un token de 2 minutos, ligado a la sesión actual y al propósito: `sessions` para
         *     cerrar otras sesiones (ADR-006) y `signing` para firmar órdenes de compra (ADR-015). Una
         *     contraseña mal escrita (invalid_current_password) cuenta como intento fallido; si ese intento
         *     bloquea la cuenta, se cierra esta sesión y la respuesta es 401 con session_closed. Una cuenta sin
         *     contraseña responde password_not_set. `signing` exige además el permiso de aprobar (por confirmar).
         */
        post: operations["reauthenticate"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Mi cuenta */
        get: operations["getMe"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/profile": {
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
         * Cambiar mis datos
         * @description Un campo que no llega no cambia; "" borra el teléfono o el documento. El documento va completo (document_incomplete), con el formato de su tipo (invalid_document) y sin repetir el de otra cuenta (document_in_use). Sin If-Match, 428.
         */
        patch: operations["updateMyProfile"];
        trace?: never;
    };
    "/me/sessions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Mis sesiones abiertas */
        get: operations["listMySessions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/sessions/{sessionId}": {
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
         * Cerrar una sesión en otro dispositivo
         * @description Exige X-Reauth-Token con el propósito `sessions`; sin él, vencido o de otra sesión, 403 con
         *     reauthentication_required. Las cuentas sin contraseña no lo necesitan (por confirmar).
         */
        delete: operations["revokeMySession"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/sessions/revoke-all": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Cerrar todas mis sesiones menos la actual
         * @description Exige X-Reauth-Token con el propósito `sessions`, igual que cerrar una.
         */
        post: operations["revokeAllMySessions"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/password": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Cambiar mi contraseña
         * @description No acepta ninguna de las 5 anteriores (password_recently_used). Una contraseña actual equivocada (invalid_current_password) cuenta para el bloqueo. Sin contraseña, password_not_set. Cierra las demás sesiones y avisa por correo.
         */
        post: operations["changeMyPassword"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/email": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Pedir el cambio de mi correo
         * @description Llega un código al correo nuevo. Si ya tiene cuenta, la respuesta es la misma y llega un aviso sin código. La contraseña se revisa como en POST /me/password; el mismo correo de hoy responde same_email.
         */
        post: operations["requestEmailChange"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/email/confirm": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Confirmar mi correo nuevo
         * @description Avisa al correo anterior. Si otra cuenta tomó el correo mientras tanto, email_taken.
         */
        post: operations["confirmEmailChange"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/policy-acceptances": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Aceptar una versión de un documento legal
         * @description Guarda la evidencia con la IP y el navegador (RNF-PRI-02). Solo versiones vigentes (policy_not_current); aceptar dos veces la misma no la duplica.
         */
        post: operations["acceptPolicies"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/legal-documents/current": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Documentos legales vigentes
         * @description Política de tratamiento de datos, autorización y términos. Pública, con Cache-Control public y max-age=300. El 429 llega con los límites públicos (TD-012).
         */
        get: operations["listCurrentLegalDocuments"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/users": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Buscar usuarios
         * @description sort acepta createdAt, email o lastLoginAt, con asc o desc (por defecto createdAt,desc).
         */
        get: operations["searchUsers"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/users/{userId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Ver un usuario */
        get: operations["getUser"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/users/{userId}/status": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Cambiar el estado de un usuario
         * @description Queda en el historial de estados (con el motivo) y en la auditoría (user.status_change). Suspender o desactivar cierra todas sus sesiones. Errores 422: cannot_change_own_status, last_admin e invalid_status_change (una cuenta pending_activation solo pasa a inactive).
         */
        post: operations["changeUserStatus"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/users/{userId}/roles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Asignar los roles de un usuario
         * @description Reemplaza los roles. Un usuario puede tener varios. Cada rol solo se asigna a su tipo de usuario (role_not_allowed) y no se le puede quitar admin a la última cuenta activa que lo tiene (last_admin). Si los roles no cambian, no hace nada. Queda en la auditoría como user_role.update.
         */
        put: operations["setUserRoles"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/users/{userId}/unlock": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Desbloquear una cuenta antes de tiempo
         * @description Quita el bloqueo por intentos fallidos. Si no estaba bloqueada, no hace nada. Queda como user.unlock.
         */
        post: operations["unlockUser"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/roles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Roles y sus permisos */
        get: operations["listRoles"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/audit-log": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Consultar la auditoría
         * @description Lo más nuevo primero. userId es quien hizo el cambio. from y to son fechas en hora de Colombia y
         *     cuentan el día completo; from después de to responde 400 con invalid_date_range. Un cursor que no
         *     sirve, invalid_cursor.
         */
        get: operations["listAuditLog"];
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
        RegisterRequest: {
            /**
             * Format: email
             * @example cliente@example.com
             */
            email: string;
            /** Format: password */
            password: string;
            /** @example Laura */
            firstName: string;
            /** @example Pérez */
            lastName: string;
            /** @description Documentos legales vigentes que acepta. Sin esto no se guarda ningún dato. */
            acceptedDocumentIds: number[];
        };
        CodeConfirmation: {
            /** Format: email */
            email: string;
            /** @example 482913 */
            code: string;
        };
        Me: {
            userId: components["schemas"]["Uuid"];
            /** Format: email */
            email: string;
            emailVerified: boolean;
            /** @enum {string} */
            userType: "internal" | "customer";
            firstName?: string;
            lastName?: string;
            /** @enum {string|null} */
            documentType?: "CC" | "CE" | "NIT" | "PP" | null;
            documentNumber?: string | null;
            phone?: string | null;
            roles: string[];
            /** @description false si solo entra con Google. */
            hasPassword?: boolean;
            /** @description Versiones vigentes que no ha aceptado. Solo se informan; exigirlas es por confirmar. */
            pendingPolicies?: components["schemas"]["LegalDocument"][];
        };
        ProfileUpdate: {
            firstName?: string;
            lastName?: string;
            /** @enum {string} */
            documentType?: "CC" | "CE" | "NIT" | "PP";
            documentNumber?: string;
            phone?: string;
        };
        Session: {
            sessionId: components["schemas"]["Uuid"];
            /** @description Resumen del navegador o la app. */
            device?: string;
            /** @description IP con el último bloque oculto. */
            approximateIp?: string;
            createdAt: components["schemas"]["Timestamp"];
            expiresAt: components["schemas"]["Timestamp"];
            current: boolean;
        };
        LegalDocument: {
            legalDocumentId: number;
            /** @enum {string} */
            documentType: "privacy_policy" | "data_processing_consent" | "terms_of_service";
            /** @example 1.0 */
            version: string;
            title: string;
            /** Format: uri */
            contentUrl: string;
            effectiveFrom: components["schemas"]["Timestamp"];
        };
        UserSummary: {
            userId: components["schemas"]["Uuid"];
            /** Format: email */
            email: string;
            firstName?: string;
            lastName?: string;
            /** @enum {string} */
            userType: "internal" | "customer";
            /** @enum {string} */
            status: "pending_activation" | "active" | "suspended" | "locked" | "inactive";
            roles: string[];
            /** @description Null si nunca ha entrado. */
            lastLoginAt?: components["schemas"]["Timestamp"] | null;
            lockedUntil?: components["schemas"]["Timestamp"] | null;
        };
        Role: {
            /** @example treasury */
            code: string;
            /** @example Tesorería */
            name: string;
            /** @example Recibe y verifica las órdenes de compra aprobadas para pagarlas */
            description: string;
            /** @enum {string} */
            userType: "internal" | "customer";
            permissions: string[];
        };
        AuditEntry: {
            userId?: components["schemas"]["Uuid"] | null;
            /** @example purchasing */
            module: string;
            /** @example purchase_order.sign */
            action: string;
            entityName: string;
            entityId: string;
            oldValues?: Record<string, never> | null;
            newValues?: Record<string, never> | null;
            createdAt: components["schemas"]["Timestamp"];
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
        CursorInfo: {
            /** @description Null cuando no hay más. */
            nextCursor?: string | null;
        };
    };
    responses: {
        /**
         * @description Sesión iniciada o renovada. La web recibe el token de renovación en la cookie
         *     (Set-Cookie); la app de campo, en el cuerpo.
         */
        SessionStarted: {
            headers: {
                /** @description refresh_token, solo en la web. */
                "Set-Cookie"?: string;
                [name: string]: unknown;
            };
            content: {
                "application/json": {
                    accessToken: string;
                    /** @example 900 */
                    expiresIn: number;
                    /** @description Solo para la app de campo. */
                    refreshToken?: string;
                };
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
        /** @description El cuerpo no viene como application/json. */
        UnsupportedMediaType: {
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
        /** @description Hay demasiadas peticiones de autenticación a la vez (service_busy). Cada una calcula Argon2, así que tienen un tope; la que no consigue turno en un segundo recibe esta respuesta sin tocar la base. Se reintenta después de Retry-After. */
        ServiceBusy: {
            headers: {
                "Retry-After": components["headers"]["RetryAfter"];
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
        /** @description La cuenta está bloqueada por intentos fallidos. */
        Locked: {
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
        /** @description No existe, o no es de quien pregunta. */
        NotFound: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
    };
    parameters: {
        UserId: components["schemas"]["Uuid"];
        /** @description field-app en la app de Expo, para recibir el token de renovación en el cuerpo. */
        ClientType: "field-app";
        /** @description Obligatorio en las rutas de auth que usan la cookie (protección CSRF). */
        RequestedWith: "XMLHttpRequest";
        /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
        IfMatch: string;
        Page: number;
        Size: number;
        /** @description Campo y sentido, por ejemplo createdAt,desc. */
        Sort: string;
        Limit: number;
        /** @description Cursor de la página anterior. */
        After: string;
    };
    requestBodies: never;
    headers: {
        /** @description Segundos que hay que esperar. */
        RetryAfter: number;
        /** @description Versión del recurso, para mandarla después en If-Match. */
        ETag: string;
    };
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    register: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RegisterRequest"];
            };
        };
        responses: {
            /** @description Registro recibido; revisa tu correo. */
            202: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            415: components["responses"]["UnsupportedMediaType"];
            422: components["responses"]["UnprocessableEntity"];
            429: components["responses"]["TooManyRequests"];
            503: components["responses"]["ServiceBusy"];
        };
    };
    activateAccount: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CodeConfirmation"];
            };
        };
        responses: {
            /** @description Cuenta activa y correo verificado. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            422: components["responses"]["UnprocessableEntity"];
            429: components["responses"]["TooManyRequests"];
            503: components["responses"]["ServiceBusy"];
        };
    };
    resendCode: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /** Format: email */
                    email: string;
                    /** @enum {string} */
                    purpose: "account_activation" | "password_reset";
                };
            };
        };
        responses: {
            /** @description Si la cuenta existe, llega un código nuevo. */
            202: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            429: components["responses"]["TooManyRequests"];
            503: components["responses"]["ServiceBusy"];
        };
    };
    login: {
        parameters: {
            query?: never;
            header: {
                /** @description field-app en la app de Expo, para recibir el token de renovación en el cuerpo. */
                "X-Client-Type"?: components["parameters"]["ClientType"];
                /** @description Obligatorio en las rutas de auth que usan la cookie (protección CSRF). */
                "X-Requested-With": components["parameters"]["RequestedWith"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /**
                     * Format: email
                     * @example cliente@example.com
                     */
                    email: string;
                    /** Format: password */
                    password: string;
                };
            };
        };
        responses: {
            200: components["responses"]["SessionStarted"];
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            423: components["responses"]["Locked"];
            429: components["responses"]["TooManyRequests"];
            503: components["responses"]["ServiceBusy"];
        };
    };
    loginWithGoogle: {
        parameters: {
            query?: never;
            header: {
                /** @description field-app en la app de Expo, para recibir el token de renovación en el cuerpo. */
                "X-Client-Type"?: components["parameters"]["ClientType"];
                /** @description Obligatorio en las rutas de auth que usan la cookie (protección CSRF). */
                "X-Requested-With": components["parameters"]["RequestedWith"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    idToken: string;
                    /** @description Solo la primera vez, cuando el correo no tiene cuenta. Los ids de todos los documentos vigentes. */
                    acceptedDocumentIds?: number[];
                };
            };
        };
        responses: {
            200: components["responses"]["SessionStarted"];
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            429: components["responses"]["TooManyRequests"];
            /** @description Falta el client ID de Google o Google no responde (google_login_unavailable), o hay demasiadas peticiones de autenticación a la vez (service_busy, con Retry-After; ver ServiceBusy en _common.yaml). */
            503: {
                headers: {
                    "Retry-After": components["headers"]["RetryAfter"];
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
        };
    };
    refreshSession: {
        parameters: {
            query?: never;
            header: {
                /** @description field-app en la app de Expo, para recibir el token de renovación en el cuerpo. */
                "X-Client-Type"?: components["parameters"]["ClientType"];
                /** @description Obligatorio en las rutas de auth que usan la cookie (protección CSRF). */
                "X-Requested-With": components["parameters"]["RequestedWith"];
            };
            path?: never;
            cookie?: never;
        };
        /** @description Solo la app de campo manda el token en el cuerpo; la web lo manda en la cookie. */
        requestBody?: {
            content: {
                "application/json": {
                    refreshToken?: string;
                };
            };
        };
        responses: {
            200: components["responses"]["SessionStarted"];
            401: components["responses"]["Unauthorized"];
        };
    };
    logout: {
        parameters: {
            query?: never;
            header: {
                /** @description Obligatorio en las rutas de auth que usan la cookie (protección CSRF). */
                "X-Requested-With": components["parameters"]["RequestedWith"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Sesión cerrada y cookie borrada. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            401: components["responses"]["Unauthorized"];
        };
    };
    requestPasswordReset: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /** Format: email */
                    email: string;
                };
            };
        };
        responses: {
            /** @description Si la cuenta existe, llega un código. */
            202: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            429: components["responses"]["TooManyRequests"];
            503: components["responses"]["ServiceBusy"];
        };
    };
    confirmPasswordReset: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CodeConfirmation"] & {
                    /** Format: password */
                    newPassword: string;
                };
            };
        };
        responses: {
            /** @description Contraseña cambiada. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            422: components["responses"]["UnprocessableEntity"];
            503: components["responses"]["ServiceBusy"];
        };
    };
    reauthenticate: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /** Format: password */
                    password: string;
                    /** @enum {string} */
                    purpose: "sessions" | "signing";
                };
            };
        };
        responses: {
            /** @description Token de reautenticación. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        reauthToken: string;
                        /** @example 120 */
                        expiresIn: number;
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            422: components["responses"]["UnprocessableEntity"];
            423: components["responses"]["Locked"];
            503: components["responses"]["ServiceBusy"];
        };
    };
    getMe: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Mi cuenta, perfil y roles. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Me"];
                };
            };
            401: components["responses"]["Unauthorized"];
        };
    };
    updateMyProfile: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ProfileUpdate"];
            };
        };
        responses: {
            /** @description Perfil actualizado, con el ETag nuevo. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Me"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            422: components["responses"]["UnprocessableEntity"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    listMySessions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Sesiones abiertas. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Session"][];
                    };
                };
            };
            401: components["responses"]["Unauthorized"];
        };
    };
    revokeMySession: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                /** @description El jti de la sesión. */
                sessionId: components["schemas"]["Uuid"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Sesión cerrada (o ya lo estaba). */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    revokeAllMySessions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Sesiones cerradas. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
        };
    };
    changeMyPassword: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /** Format: password */
                    currentPassword: string;
                    /** Format: password */
                    newPassword: string;
                };
            };
        };
        responses: {
            /** @description Contraseña cambiada. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            422: components["responses"]["UnprocessableEntity"];
            423: components["responses"]["Locked"];
            503: components["responses"]["ServiceBusy"];
        };
    };
    requestEmailChange: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /** Format: email */
                    newEmail: string;
                    /** Format: password */
                    password: string;
                };
            };
        };
        responses: {
            /** @description Código enviado al correo nuevo. */
            202: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            422: components["responses"]["UnprocessableEntity"];
            423: components["responses"]["Locked"];
            503: components["responses"]["ServiceBusy"];
        };
    };
    confirmEmailChange: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    code: string;
                };
            };
        };
        responses: {
            /** @description Correo cambiado y verificado. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
            503: components["responses"]["ServiceBusy"];
        };
    };
    acceptPolicies: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    legalDocumentIds: number[];
                };
            };
        };
        responses: {
            /** @description Aceptación registrada. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    listCurrentLegalDocuments: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description La versión vigente de cada tipo. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["LegalDocument"][];
                    };
                };
            };
            429: components["responses"]["TooManyRequests"];
        };
    };
    searchUsers: {
        parameters: {
            query?: {
                /** @description Parte del correo o del nombre, sin importar mayúsculas. */
                q?: string;
                /** @description locked trae las cuentas con el bloqueo por intentos vigente. */
                status?: "pending_activation" | "active" | "suspended" | "locked" | "inactive";
                role?: string;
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
            /** @description Usuarios. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["UserSummary"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
        };
    };
    getUser: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                userId: components["parameters"]["UserId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description El usuario. El ETag sale del estado y los roles. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["UserSummary"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    changeUserStatus: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                userId: components["parameters"]["UserId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /** @enum {string} */
                    status: "active" | "suspended" | "inactive";
                    reason: string;
                };
            };
        };
        responses: {
            /** @description Estado cambiado, con la versión nueva. */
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
            412: components["responses"]["PreconditionFailed"];
            422: components["responses"]["UnprocessableEntity"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    setUserRoles: {
        parameters: {
            query?: never;
            header?: {
                /** @description Opcional por ahora: el ETag de GET /users/{userId}, que sale del estado y los roles. Si cambió, 412. */
                "If-Match"?: string;
            };
            path: {
                userId: components["parameters"]["UserId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    roles: string[];
                };
            };
        };
        responses: {
            /** @description Roles asignados. */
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
            412: components["responses"]["PreconditionFailed"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    unlockUser: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                userId: components["parameters"]["UserId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Cuenta desbloqueada (o no estaba bloqueada). */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    listRoles: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Roles. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Role"][];
                    };
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
        };
    };
    listAuditLog: {
        parameters: {
            query?: {
                module?: string;
                entityName?: string;
                entityId?: string;
                userId?: components["schemas"]["Uuid"];
                /** @description Desde este día, incluido (hora de Colombia). */
                from?: string;
                /** @description Hasta este día, incluido (hora de Colombia). */
                to?: string;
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
            /** @description Entradas de auditoría, las más nuevas primero. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["AuditEntry"][];
                    } & components["schemas"]["CursorInfo"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
        };
    };
}
