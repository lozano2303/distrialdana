// Generado desde distrialdana-docs/07-api/contracts/06-customers.yaml con scripts/generate.mjs. No editar a mano.

export interface paths {
    "/customers": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Buscar clientes
         * @description Solo lectura: los datos vienen del ERP. Al coordinador de mercadeo no le llegan deliveryRejections, falseOrders ni reservationsSuspended. Errores. 400 invalid_sort, invalid_query (q de más de 100 caracteres) o invalid_page.
         */
        get: operations["searchCustomers"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/customers/{customerId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Ver un cliente
         * @description Trae la sucursal del registro y, solo al administrador, la cuenta. Al coordinador de mercadeo no le llegan la cuenta, los contadores ni si tiene las reservas suspendidas. Errores. 404 customer_not_found.
         */
        get: operations["getCustomer"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/business-registration": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * El registro de mi negocio
         * @description Todo lo que registré, con mis sucursales, mi estado y los cambios que pedí. Cuando está aprobado, cada sucursal trae su
         *     cliente y si puede reservar. 404 si todavía no lo he enviado.
         */
        get: operations["getMyBusinessRegistration"];
        put?: never;
        /**
         * Registrar mi negocio
         * @description El cliente escribe todos los datos desde cero. La respuesta nunca dice si el documento ya
         *     existe en el ERP o ya tiene cuenta (Q-017): eso lo ve solo el revisor. 409 si mi cuenta ya
         *     tiene un registro pendiente, en cartera o aprobado. 422 si un municipio no existe.
         */
        post: operations["submitBusinessRegistration"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/business-registration/contact": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Cambiar el teléfono y el correo de mi negocio
         * @description Quedan al instante en el registro y en los clientes de todas sus sucursales, y pasan a la lista de
         *     cambios para el ERP. Si no cambia nada, no hace nada. 404 registration_not_found.
         *     409 registration_not_approved.
         */
        put: operations["updateMyBusinessContact"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/business-registration/changes": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Pedir un cambio de mi negocio
         * @description La razón social y el nombre, los datos de una sucursal o una sucursal nueva. Queda en revisión y
         *     mientras tanto mandan los datos anteriores. La respuesta nunca dice nada del ERP.
         *     404 registration_not_found o branch_not_found (también si la sucursal es de otra cuenta).
         *     409 registration_not_approved, change_already_open o branch_disabled.
         *     422 nothing_to_change o unknown_municipality.
         */
        post: operations["requestBusinessChange"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/business-registration/changes/{changeId}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Cancelar un cambio que pedí
         * @description 404 change_not_found, también si es de otra cuenta. 409 change_not_open si ya lo revisaron.
         */
        post: operations["cancelBusinessChange"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/me/business-registration/quick-review": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Pedir la verificación rápida
         * @description Para cuando el cliente quiere comprar ya. La solicitud pasa de primera y a los revisores de
         *     su agencia les llega un aviso al instante (QuickReviewRequested). Pedirla otra vez no hace
         *     nada nuevo. 409 si el registro no está pendiente.
         */
        post: operations["requestQuickReview"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/business-registrations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Registros por revisar
         * @description Las verificaciones rápidas primero, luego las más viejas. Cartera ve las de cliente nuevo.
         */
        get: operations["listBusinessRegistrations"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/business-registrations/{registrationId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Revisar un registro
         * @description Los datos del cliente al lado de los clientes del ERP con el mismo documento, con lo que
         *     cambió y la coincidencia sugerida para cada sucursal. Solo para el personal.
         */
        get: operations["getBusinessRegistration"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/business-registrations/{registrationId}/approve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Aprobar un registro
         * @description El botón "Aprobar". Cada sucursal queda unida a un cliente: `customerId` si ya está en el ERP
         *     (asesor comercial o administrador), o `erpCode` si cartera lo acaba de crear allá (solo para
         *     registros en new_customer). Lo que cambió pasa a la lista de cambios para el ERP. Queda en la
         *     auditoría. 409 si el documento ya tiene otra cuenta aprobada, si un cliente ya es de otra cuenta o si
         *     el código ya existe. 422 si faltan o sobran sucursales, si un cliente no existe, si se manda un código
         *     para un registro que no está en cartera o si ninguna agencia atiende el municipio del cliente nuevo.
         */
        post: operations["approveBusinessRegistration"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/business-registrations/{registrationId}/send-to-credit": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Pasar a cartera como cliente nuevo
         * @description El negocio no está en el ERP. Queda en new_customer y le llega el aviso a cartera.
         */
        post: operations["sendRegistrationToCredit"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/business-registrations/{registrationId}/reject": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Rechazar o retirar un registro
         * @description Si estaba aprobado, queda retirado (revoked) y la cuenta deja de poder reservar. Al cliente le llega el
         *     motivo. Uno ya rechazado o retirado se deja como está.
         */
        post: operations["rejectBusinessRegistration"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/business-changes": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Cambios por revisar
         * @description Los que piden los clientes de su negocio aprobado, los más viejos primero. Por defecto, los abiertos; a
         *     quien solo es de cartera, las sucursales nuevas que esperan su código del ERP.
         */
        get: operations["listBusinessChanges"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/business-changes/{changeId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Revisar un cambio
         * @description Lo que hay hoy al lado de lo que pide. En una sucursal nueva, los clientes del ERP con el mismo
         *     documento y la coincidencia sugerida. Solo para el personal. 404 change_not_found.
         */
        get: operations["getBusinessChange"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/business-changes/{changeId}/approve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Aprobar un cambio
         * @description Aplica los datos nuevos. En main_info y branch_update lleva `syncErp`: con false, el cambio queda solo en la
         *     plataforma y la importación no lo vuelve a pedir. Un new_branch se une a un cliente, con `customerId` si ya está
         *     en el ERP o con `erpCode` si cartera lo acaba de crear (solo en new_customer). Uno pendiente lo aprueba un asesor
         *     o un administrador; uno en cartera, cartera o un administrador. Queda en la auditoría.
         *     404 change_not_found. 409 change_not_open, customer_has_account o erp_code_taken.
         *     422 erp_sync_required (cambia el municipio y llega syncErp false), invalid_branch_link, duplicate_customer,
         *     unknown_customer, erp_code_not_allowed o municipality_not_covered.
         */
        post: operations["approveBusinessChange"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/business-changes/{changeId}/send-to-credit": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Pasar una sucursal nueva a cartera
         * @description La sucursal no está en el ERP. Solo para un new_branch pendiente: si no, 409 change_not_open o
         *     422 not_a_new_branch. Le llega el aviso a cartera.
         */
        post: operations["sendBusinessChangeToCredit"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/business-changes/{changeId}/reject": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Rechazar un cambio
         * @description No cambia ningún dato. Al cliente le llega el motivo. 409 change_not_open.
         */
        post: operations["rejectBusinessChange"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/erp-changes": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Cambios para el ERP
         * @description Clientes nuevos y datos que cambiaron. Por defecto los pendientes de cargar en el ERP, los más viejos
         *     primero; con `exported=true`, los cargados, los últimos primero.
         */
        get: operations["listErpChanges"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/erp-changes/export": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Descargar los cambios para el ERP
         * @description Todos los pendientes, una fila por campo, para que cartera vea cada dato al lado del que tiene el ERP.
         *     Columnas: cambio, tipo, codigo_erp, documento, campo, valor_erp, valor_nuevo, fecha (hora de Colombia).
         *     Separado por punto y coma y con BOM, para que Excel en español lo abra con tildes; lo que empieza como
         *     fórmula lleva un apóstrofo delante. Descargar no marca nada: cartera marca después lo que cargó.
         *     El formato exacto que carga el ERP está por confirmar (Q-055).
         */
        get: operations["exportErpChanges"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/erp-changes/mark-exported": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Marcar cambios como cargados en el ERP
         * @description Los que ya estaban cargados se dejan como están. 422 si un cambio no existe. Queda en la auditoría.
         */
        post: operations["markErpChangesExported"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/customers/{customerId}/branch/disable": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Deshabilitar la sucursal de un cliente
         * @description El cliente no puede pedir desde ella; su cuenta y sus otras sucursales siguen igual. Cancela su cambio
         *     abierto, si tiene, y al cliente le llega el motivo. Con `syncErp`, la inactivación pasa a la lista de cambios
         *     para el ERP.
         *     Queda en la auditoría. 404 customer_not_found o branch_not_found (el cliente no tiene cuenta).
         *     409 branch_status_unchanged si ya estaba así.
         */
        post: operations["disableCustomerBranch"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/customers/{customerId}/branch/enable": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Habilitar otra vez la sucursal de un cliente
         * @description El cliente puede volver a pedir desde ella. Con `syncErp`, la activación pasa a la lista de cambios para el ERP.
         *     Queda en la auditoría. 404 customer_not_found o branch_not_found (el cliente no tiene cuenta).
         *     409 branch_status_unchanged si ya estaba así.
         */
        post: operations["enableCustomerBranch"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/customers/{customerId}/incidents": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Incidencias del negocio de un cliente
         * @description Pedidos que no recibió en la entrega y cancelaciones por posible orden falsa, de todas las sucursales
         *     del negocio. Si el cliente no está unido a un negocio aprobado, solo las suyas. Siguen saliendo
         *     aunque ya no cuenten para suspender.
         *     404 customer_not_found.
         */
        get: operations["listCustomerIncidents"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/customers/{customerId}/reservation-suspensions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Historial de suspensiones de reservas
         * @description Las de todo el negocio. Si está suspendido, la activa viene de primera, sin liftedAt.
         *     404 customer_not_found.
         */
        get: operations["listReservationSuspensions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/customers/{customerId}/reservation-suspensions/lift": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Levantar la suspensión de reservas
         * @description La de todo el negocio, desde cualquiera de sus sucursales. Las posibles órdenes falsas anteriores ya
         *     no cuentan para suspenderlo otra vez. Una sucursal deshabilitada o inactiva sigue sin poder pedir.
         *     Publica CustomerReservationsRestored, le avisa al cliente y queda en la auditoría.
         *     404 customer_not_found. 409 reservations_not_suspended si no está suspendido o ya la levantaron.
         */
        post: operations["liftReservationSuspension"];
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
        /** @description deliveryRejections, falseOrders y reservationsSuspended vienen siempre, menos al coordinador de mercadeo. */
        Customer: {
            customerId: components["schemas"]["Uuid"];
            /** @example C-00123 */
            erpCode: string;
            /** @example Tienda de Ejemplo */
            businessName: string;
            /** @description Dato personal si es persona natural. */
            taxId?: string | null;
            /** @description Del ERP. Dato personal. */
            phone?: string | null;
            /** @description Del ERP. Dato personal. */
            email?: string | null;
            agencyId: number;
            municipalityId?: number | null;
            /** @description Municipio y departamento, por ejemplo "Neiva, Huila". */
            municipalityName?: string | null;
            zone?: string | null;
            /** @description Dato personal. */
            address?: string | null;
            latitude?: number | null;
            longitude?: number | null;
            salesChannel?: string | null;
            active: boolean;
            /** @description Pedidos que no recibió en la entrega, desde siempre. */
            deliveryRejections?: number;
            /** @description Cotizaciones de esta sucursal que le cancelaron por posible orden falsa, desde siempre. El límite para suspender mira todo el negocio y 90 días (Q-018). */
            falseOrders?: number;
            /** @description De todo el negocio: si una sucursal llegó al límite, todas salen suspendidas (HU-CUS-003). */
            reservationsSuspended?: boolean;
            /** @description Su sucursal en el registro aprobado (HU-CUS-007). Solo al ver un cliente; no viene si no tiene cuenta. */
            branch?: {
                branchId: number;
                disabled: boolean;
                disabledReason?: string | null;
            };
            /** @description La cuenta de la plataforma (HU-CUS-006). Solo al ver un cliente y solo para el administrador; no viene si no tiene cuenta. */
            account?: {
                userId: components["schemas"]["Uuid"];
                /** @description Sucursales de la cuenta. */
                branchCount: number;
                /** @description Cuántas siguen habilitadas, para avisar antes de deshabilitar la última. */
                enabledBranchCount: number;
            };
            syncedAt?: components["schemas"]["Timestamp"] | null;
        };
        /** @enum {string} */
        RegistrationStatus: "pending" | "new_customer" | "approved" | "rejected" | "revoked";
        BranchInput: {
            /** @description Dato personal. */
            address: string;
            neighborhood?: string | null;
            municipalityId: number;
            /** @description Del GPS del celular. */
            latitude?: number | null;
            longitude?: number | null;
        };
        BusinessRegistrationInput: {
            /** @example NIT */
            documentType: string;
            /** @example 900000000-0 */
            taxId: string;
            /** @example Comercializadora de Ejemplo */
            legalName: string;
            /** @example Tienda de Ejemplo */
            businessName: string;
            /** @example 3000000000 */
            phone: string;
            /** Format: email */
            email: string;
            branches: components["schemas"]["BranchInput"][];
        };
        MyBranch: components["schemas"]["BranchInput"] & {
            branchId: number;
            customerId?: components["schemas"]["Uuid"] | null;
            agencyId?: number | null;
            /** @description false si no está aprobado, si está deshabilitada, si el cliente está inactivo o si tiene las reservas suspendidas. */
            canReserve: boolean;
            /** @description La deshabilitó un administrador (HU-CUS-007). */
            disabled?: boolean;
            disabledReason?: string | null;
        };
        MyBusinessRegistration: {
            registrationId: components["schemas"]["Uuid"];
            status: components["schemas"]["RegistrationStatus"];
            businessName: string;
            /** @description De aquí a changes, lo que registró el cliente; nunca datos del ERP (HU-CUS-005). */
            documentType?: string;
            taxId?: string;
            legalName?: string;
            phone?: string;
            email?: string;
            /** @description Los cambios en revisión y, en cada sección sin uno en revisión, el último si se rechazó. */
            changes?: components["schemas"]["MyBusinessChange"][];
            quickReviewRequested: boolean;
            /** @description Motivo si se rechazó o se retiró. */
            reviewNote?: string | null;
            branches: components["schemas"]["MyBranch"][];
            createdAt: components["schemas"]["Timestamp"];
        };
        BusinessContactInput: {
            /** @example 3000000000 */
            phone: string;
            /** Format: email */
            email: string;
        };
        /** @enum {string} */
        BusinessChangeType: "main_info" | "branch_update" | "new_branch";
        /** @enum {string} */
        BusinessChangeStatus: "pending" | "new_customer" | "approved" | "rejected" | "cancelled";
        MainInfoInput: {
            /** @example Comercializadora de Ejemplo */
            legalName: string;
            /** @example Tienda de Ejemplo */
            businessName: string;
        };
        /** @description mainInfo en main_info; branchId y branch en branch_update; branch en new_branch. */
        BusinessChangeInput: {
            changeType: components["schemas"]["BusinessChangeType"];
            mainInfo?: components["schemas"]["MainInfoInput"];
            branchId?: number;
            branch?: components["schemas"]["BranchInput"];
        };
        /** @description Para el cliente está en revisión, aplicado, rechazado o cancelado. Que pasó a cartera no se le dice. */
        MyBusinessChange: {
            changeId: components["schemas"]["Uuid"];
            changeType: components["schemas"]["BusinessChangeType"];
            /** @enum {string} */
            status: "in_review" | "approved" | "rejected" | "cancelled";
            mainInfo?: components["schemas"]["MainInfoInput"];
            branchId?: number;
            branch?: components["schemas"]["BranchInput"];
            /** @description Motivo si se rechazó. */
            reviewNote?: string | null;
            createdAt: components["schemas"]["Timestamp"];
        };
        BusinessChangeSummary: {
            changeId: components["schemas"]["Uuid"];
            registrationId: components["schemas"]["Uuid"];
            changeType: components["schemas"]["BusinessChangeType"];
            status: components["schemas"]["BusinessChangeStatus"];
            businessName: string;
            /** @description La agencia de la sucursal; en main_info, las de todas sus sucursales. */
            agencyIds: number[];
            createdAt: components["schemas"]["Timestamp"];
        };
        BusinessChangeReview: components["schemas"]["BusinessChangeSummary"] & {
            version: number;
            currentMainInfo?: components["schemas"]["MainInfoInput"];
            mainInfo?: components["schemas"]["MainInfoInput"];
            branchId?: number;
            customerId?: components["schemas"]["Uuid"];
            currentBranch?: components["schemas"]["BranchInput"];
            branch?: components["schemas"]["BranchInput"];
            /** @description Lo que cambia frente a lo de hoy. Vacío en una sucursal nueva. */
            changedFields: string[];
            /** @description Si cambia el municipio. */
            erpSyncRequired?: boolean;
            /** @description Si el municipio nuevo es de otra agencia. */
            agencyChanges?: boolean;
            /** @description Solo en una sucursal nueva. Clientes del ERP con el mismo documento que no están unidos a una cuenta. */
            erpCustomers?: components["schemas"]["Customer"][];
            suggestedCustomerId?: components["schemas"]["Uuid"] | null;
        };
        /** @description syncErp en main_info y branch_update; customerId o erpCode, uno solo, en new_branch. */
        BusinessChangeApproval: {
            syncErp?: boolean;
            customerId?: components["schemas"]["Uuid"];
            /** @example C-00123 */
            erpCode?: string;
        };
        ReasonInput: {
            note: string;
        };
        BranchStatusInput: {
            /**
             * @description El cliente lo lee.
             * @example La tienda cerró
             */
            reason: string;
            /** @description Si pasa también a la lista de cambios para el ERP. Si allá ya está así, no se agrega nada. */
            syncErp: boolean;
        };
        BusinessRegistrationSummary: {
            registrationId: components["schemas"]["Uuid"];
            status: components["schemas"]["RegistrationStatus"];
            businessName: string;
            /** @description Agencias de sus sucursales, según el municipio. */
            agencyIds: number[];
            quickReviewRequested: boolean;
            /** @description Si hay clientes del ERP con el mismo documento. */
            hasErpMatch?: boolean;
            createdAt: components["schemas"]["Timestamp"];
        };
        BusinessRegistrationReview: components["schemas"]["BusinessRegistrationInput"] & {
            registrationId: components["schemas"]["Uuid"];
            status: components["schemas"]["RegistrationStatus"];
            version: number;
            quickReviewRequested: boolean;
            /** @description Si el documento ya tiene otra cuenta aprobada. Solo lo ve el personal. */
            documentHasApprovedAccount: boolean;
            /** @description Clientes del ERP con el mismo documento. */
            erpCustomers?: components["schemas"]["Customer"][];
            branchReviews: {
                branchId: number;
                branch: components["schemas"]["BranchInput"];
                suggestedCustomerId?: components["schemas"]["Uuid"] | null;
                /** @description Lo que cambió frente al cliente sugerido. */
                changedFields?: string[];
            }[];
            createdAt: components["schemas"]["Timestamp"];
        };
        ErpChange: {
            changeId: number;
            customerId: components["schemas"]["Uuid"];
            erpCode?: string;
            /** @enum {string} */
            changeType: "new_customer" | "data_update";
            changes: {
                field: string;
                erpValue?: string | null;
                newValue: string | null;
            }[];
            exportedAt?: components["schemas"]["Timestamp"] | null;
            createdAt: components["schemas"]["Timestamp"];
        };
        Incident: {
            incidentId: number;
            /** @enum {string} */
            incidentType: "delivery_rejection" | "false_order";
            /** @description La sucursal del negocio en la que pasó. */
            customerId: components["schemas"]["Uuid"];
            /** @description La de esa sucursal. Dato personal. */
            address?: string | null;
            /** @description La cotización que se canceló, o el pedido que no recibió. */
            sourceId: components["schemas"]["Uuid"];
            /** @description Lo que escribió quien la marcó. El cliente no lo ve. */
            reason?: string | null;
            /** @description Quién la marcó. */
            createdByName?: string | null;
            createdAt: components["schemas"]["Timestamp"];
        };
        Suspension: {
            suspensionId: number;
            /** @example 3 cancelaciones por posible orden falsa en 90 días */
            reason: string;
            /** @description Hoy siempre es true. */
            suspendedBySystem: boolean;
            liftedAt?: components["schemas"]["Timestamp"] | null;
            /** @description El administrador que la levantó. */
            liftedByName?: string | null;
            liftNote?: string | null;
            createdAt: components["schemas"]["Timestamp"];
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
        CustomerId: components["schemas"]["Uuid"];
        RegistrationId: components["schemas"]["Uuid"];
        ChangeId: components["schemas"]["Uuid"];
        Page: number;
        Size: number;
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
        /** @description Versión del recurso, para mandarla después en If-Match. */
        ETag: string;
    };
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    searchCustomers: {
        parameters: {
            query?: {
                /** @description Parte del nombre del negocio, sin importar tildes ni mayúsculas; el comienzo del código del ERP; o, desde 3 caracteres, el comienzo del documento (NIT o cédula) sin puntos, guiones ni espacios. */
                q?: string;
                agencyId?: number;
                /** @description Sin este filtro salen activos e inactivos. */
                active?: boolean;
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
                /** @description businessName o erpCode, con asc o desc. Por defecto businessName,asc. */
                sort?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Clientes. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Customer"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
        };
    };
    getCustomer: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                customerId: components["parameters"]["CustomerId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description El cliente, con sus contadores y si tiene las reservas suspendidas. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Customer"];
                };
            };
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    getMyBusinessRegistration: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Mi registro. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MyBusinessRegistration"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    submitBusinessRegistration: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BusinessRegistrationInput"];
            };
        };
        responses: {
            /** @description Registro enviado; queda pendiente. */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MyBusinessRegistration"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    updateMyBusinessContact: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BusinessContactInput"];
            };
        };
        responses: {
            /** @description Mi registro, con los datos nuevos. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MyBusinessRegistration"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    requestBusinessChange: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BusinessChangeInput"];
            };
        };
        responses: {
            /** @description Cambio enviado; queda en revisión. */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MyBusinessChange"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    cancelBusinessChange: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                changeId: components["parameters"]["ChangeId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Cambio cancelado. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
        };
    };
    requestQuickReview: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Verificación rápida pedida. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    listBusinessRegistrations: {
        parameters: {
            query?: {
                status?: components["schemas"]["RegistrationStatus"];
                agencyId?: number;
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Registros. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["BusinessRegistrationSummary"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
        };
    };
    getBusinessRegistration: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                registrationId: components["parameters"]["RegistrationId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description El registro para revisar. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["BusinessRegistrationReview"];
                };
            };
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    approveBusinessRegistration: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                registrationId: components["parameters"]["RegistrationId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    branches: {
                        branchId: number;
                        customerId?: components["schemas"]["Uuid"];
                        /** @example C-00123 */
                        erpCode?: string;
                    }[];
                };
            };
        };
        responses: {
            /** @description Registro aprobado. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            422: components["responses"]["UnprocessableEntity"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    sendRegistrationToCredit: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                registrationId: components["parameters"]["RegistrationId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Enviado a cartera. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    rejectBusinessRegistration: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                registrationId: components["parameters"]["RegistrationId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    note: string;
                };
            };
        };
        responses: {
            /** @description Registro rechazado o retirado. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    listBusinessChanges: {
        parameters: {
            query?: {
                status?: components["schemas"]["BusinessChangeStatus"];
                agencyId?: number;
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Cambios. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["BusinessChangeSummary"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
        };
    };
    getBusinessChange: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                changeId: components["parameters"]["ChangeId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description El cambio para revisar. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["BusinessChangeReview"];
                };
            };
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    approveBusinessChange: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                changeId: components["parameters"]["ChangeId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BusinessChangeApproval"];
            };
        };
        responses: {
            /** @description Cambio aplicado. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            422: components["responses"]["UnprocessableEntity"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    sendBusinessChangeToCredit: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                changeId: components["parameters"]["ChangeId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Enviada a cartera. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            422: components["responses"]["UnprocessableEntity"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    rejectBusinessChange: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                changeId: components["parameters"]["ChangeId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReasonInput"];
            };
        };
        responses: {
            /** @description Cambio rechazado. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
        };
    };
    listErpChanges: {
        parameters: {
            query?: {
                exported?: boolean;
                page?: components["parameters"]["Page"];
                size?: components["parameters"]["Size"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Cambios. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["ErpChange"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
        };
    };
    exportErpChanges: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description CSV en UTF-8. */
            200: {
                headers: {
                    /** @description attachment; filename="cambios-erp-AAAA-MM-DD.csv" */
                    "Content-Disposition"?: string;
                    [name: string]: unknown;
                };
                content: {
                    "text/csv": string;
                };
            };
            403: components["responses"]["Forbidden"];
        };
    };
    markErpChangesExported: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    changeIds: number[];
                };
            };
        };
        responses: {
            /** @description Marcados como cargados. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    disableCustomerBranch: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                customerId: components["parameters"]["CustomerId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BranchStatusInput"];
            };
        };
        responses: {
            /** @description Sucursal deshabilitada. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
        };
    };
    enableCustomerBranch: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                customerId: components["parameters"]["CustomerId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BranchStatusInput"];
            };
        };
        responses: {
            /** @description Sucursal habilitada. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
        };
    };
    listCustomerIncidents: {
        parameters: {
            query?: {
                limit?: components["parameters"]["Limit"];
                /** @description Cursor de la página anterior. */
                after?: components["parameters"]["After"];
            };
            header?: never;
            path: {
                customerId: components["parameters"]["CustomerId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Incidencias, las más nuevas primero. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Incident"][];
                    } & components["schemas"]["CursorInfo"];
                };
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    listReservationSuspensions: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                customerId: components["parameters"]["CustomerId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Suspensiones, la más nueva primero. Vacío si nunca lo han suspendido. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Suspension"][];
                    };
                };
            };
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    liftReservationSuspension: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                customerId: components["parameters"]["CustomerId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /** @description Qué revisó el administrador. El cliente no la ve. */
                    note: string;
                };
            };
        };
        responses: {
            /** @description Suspensión levantada. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
        };
    };
}
