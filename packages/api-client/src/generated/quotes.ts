// Generado desde distrialdana-docs/07-api/contracts/07-quotes.yaml con scripts/generate.mjs. No editar a mano.

export interface paths {
    "/carts/me": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Mi carrito
         * @description Si nunca ha agregado nada, llega vacío y con su ETag, para el primer cambio. Si la cuenta tiene una
         *     sola sucursal que puede pedir, ya viene escogida. Consultarlo no renueva la reserva.
         */
        get: operations["getMyCart"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/carts/me/branch": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Escoger o cambiar la sucursal del carrito
         * @description Si la nueva es de la misma agencia, las cajas siguen apartadas. Si es de otra, se sueltan y se apartan
         *     en la nueva, todo en un paso; lo que no alcance llega en adjustments. Renueva los 5 minutos.
         *     404 si la sucursal no es de la cuenta.
         */
        put: operations["setCartBranch"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/carts/me/items": {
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
         * Vaciar el carrito
         * @description Quita todo y libera las cajas. La sucursal escogida se conserva.
         */
        delete: operations["clearCart"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/carts/me/items/{presentationId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * Poner las cajas de una presentación en el carrito
         * @description Deja la presentación en esa cantidad total de cajas, las reserva y reinicia los 5 minutos de todo el
         *     carrito. Si la reserva ya había vencido, vuelve a apartar el carrito completo y lo que no alcance de
         *     los demás productos llega en adjustments.
         *     No permite más cajas de las disponibles (409 stock_not_available, con availableBoxes) ni más del tope
         *     por presentación (422 box_limit_exceeded, con maxBoxes; se propone 50, por confirmar). Tampoco más de
         *     100 productos distintos (422 cart_full, por confirmar). Si se rechaza, el carrito queda igual.
         */
        put: operations["setCartItem"];
        post?: never;
        /**
         * Quitar una presentación del carrito
         * @description Libera sus cajas y, si la sucursal puede pedir, reinicia los 5 minutos del resto del carrito.
         */
        delete: operations["removeCartItem"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/carts/me/reserve": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Volver a reservar el carrito
         * @description Aparta lo que haya de cada producto y empieza otros 5 minutos. Lo que no alcance llega en adjustments.
         *     Con la reserva vigente, solo la renueva y aparta lo que faltaba.
         */
        post: operations["reserveCart"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/carts/me/submit": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Enviar el carrito como solicitud de cotización
         * @description Crea la cotización en revisión para la sucursal del carrito, pasa la reserva a en revisión y deja
         *     el carrito vacío. Si la reserva había vencido, vuelve a apartar todo antes de enviarlo.
         *     Solo se envía completo: si algún producto no alcanza, se agotó o salió del catálogo, responde
         *     409 cart_not_available y el carrito queda igual.
         */
        post: operations["submitCart"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/quotes": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Listar cotizaciones
         * @description El cliente ve solo las de su cuenta, de todas sus sucursales, la más nueva primero, y no manda view.
         *     El asesor y el administrador mandan view (si no, 400 view_required): pending son las en revisión sin
         *     tomar de su agencia, o de todas si no tiene agencia, la más vieja primero; mine son las que tomó: primero
         *     las que le falta cotizar, después las cotizadas y al final las terminadas (12-ux-ui/quote-pricing.md#p1-pendientes).
         *     El administrador no tiene mine.
         */
        get: operations["listQuotes"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/quotes/{quoteId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Ver una cotización */
        get: operations["getQuote"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/quotes/{quoteId}/take": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Tomar una solicitud
         * @description El primer asesor de la agencia que la toma la atiende (12-ux-ui/quote-pricing.md#p2-tomar). Quien no tiene
         *     agencia asignada toma de cualquiera. Tomarla otra vez quien ya la tiene no cambia nada.
         */
        post: operations["takeQuote"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/quotes/{quoteId}/release": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Devolver una solicitud a pendientes
         * @description Solo el asesor que la tomó y mientras no tenga precios. Vuelve a las pendientes de la agencia y se les avisa
         *     otra vez a los asesores (12-ux-ui/quote-pricing.md#p2-tomar).
         */
        post: operations["releaseQuote"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/quotes/{quoteId}/price": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Poner precios y enviar la cotización
         * @description Solo el asesor que la tomó, con el precio por caja de todos los renglones, una vez cada uno, en pesos enteros
         *     (centavos en 00) y mayor que cero. El servidor calcula el renglón, el subtotal, el IVA con el porcentaje
         *     configurado (redondeado al peso) y el total, y la deja cotizada (12-ux-ui/quote-pricing.md#p3-poner-precios).
         *     Los plazos del cliente llegan con HU-QUO-015.
         */
        post: operations["priceQuote"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/quotes/{quoteId}/cancel": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Cancelar una cotización
         * @description El cliente cancela la suya mientras esté en revisión o cotizada, y puede decir el motivo en motive;
         *     queda con customer_request. El asesor que la tomó manda reason: customer_inactive o
         *     possible_false_order, solo si pasaron 15 minutos desde su primer mensaje del chat que el cliente
         *     no ha contestado; el segundo motivo suma al contador de abuso. Libera las cajas. La del asesor no
         *     cuenta para el límite de cancelaciones del cliente. Sin If-Match: la cotización se revisa
         *     bloqueada.
         */
        post: operations["cancelQuote"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/quotes/{quoteId}/return-to-cart": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Devolver la cotización al carrito para ajustar cantidades
         * @description El cliente devuelve la suya mientras esté en revisión o cotizada, y solo con el carrito vacío.
         *     El carrito queda con la sucursal, los productos y las cajas de la cotización, y las cajas pasan
         *     apartadas al carrito con 5 minutos nuevos, sin liberarse. La cotización queda returned_to_cart,
         *     sin plazos, y no cuenta como cancelación del día. Sin If-Match: la cotización se revisa bloqueada
         *     (12-ux-ui/quote-adjust.md).
         */
        post: operations["returnQuoteToCart"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/quotes/{quoteId}/confirm": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Confirmar la cotización como pedido
         * @description Solo el cliente de la cuenta, sin suspensión, y solo una cotización cotizada. Crea el pedido con los
         *     montos de la cotización, descuenta del stock las cajas reservadas y deja la cotización en ordered, en
         *     una sola transacción. Un pedido por cotización: si se confirma dos veces, la segunda recibe 409 con el
         *     pedido que ya existe. Con bank_transfer el pedido queda esperando el pago (startOrderPayment)
         *     (12-ux-ui/quote-confirm.md#c1-confirmar).
         */
        post: operations["confirmQuote"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/quotes/{quoteId}/messages": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Mensajes de una cotización
         * @description Solo el cliente de la cotización y el asesor que la tomó; cualquier otro recibe 404, como si no
         *     existiera. Trae también los mensajes del sistema, que quedan al cambiar de estado. Una cotización
         *     que nadie ha tomado responde la lista vacía. La web pide limit=30 y, con after, los anteriores
         *     (12-ux-ui/quote-chat.md).
         */
        get: operations["listQuoteMessages"];
        put?: never;
        /**
         * Escribir en el chat
         * @description El cliente de la cotización o el asesor que la tomó, mientras esté en revisión tomada o cotizada.
         *     El texto se guarda sin los espacios del inicio y del final, y no se edita ni se borra. Llega a la
         *     otra persona por tiempo real (quote_message_created); si al minuto sigue sin leer, le llega un
         *     aviso, uno por conversación. Hasta 20 mensajes por minuto por persona (por confirmar).
         *     quickAction solo acepta ask: las preguntas listas del cliente (12-ux-ui/quote-chat.md).
         */
        post: operations["sendQuoteMessage"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/quotes/{quoteId}/messages/read": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Marcar como leídos los mensajes de la otra persona
         * @description Marca como leídos los mensajes de la otra persona que no lo estaban; si no hay ninguno, igual 204.
         *     Los propios y los del sistema no cambian. Quien escribió los ve como "Visto" por tiempo real
         *     (quote_messages_read). También en una cotización que ya terminó.
         */
        post: operations["markQuoteMessagesRead"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/orders": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Listar pedidos
         * @description El cliente ve los suyos; el asesor, los de sus cotizaciones.
         */
        get: operations["listOrders"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/orders/{orderId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Ver un pedido
         * @description El cliente del pedido, el asesor que cotizó la cotización y el administrador. Es el recibo del cliente
         *     (12-ux-ui/quote-confirm.md#c2-el-recibo).
         */
        get: operations["getOrder"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/orders/{orderId}/status": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Avanzar el estado de un pedido
         * @description Propuesta del ciclo del pedido (por confirmar con la gerencia y quién lo registra). Publica
         *     OrderPreparationStarted (en alistamiento), OrderDispatched (despachado) u OrderDelivered (entregado).
         */
        post: operations["advanceOrderStatus"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/orders/{orderId}/delivery-rejection": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Registrar que el cliente no recibió el pedido
         * @description Motivo obligatorio. Suma un rechazo al cliente; las cajas vuelven al stock cuando regresan.
         */
        post: operations["rejectAtDelivery"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/orders/{orderId}/delivery-address/confirm": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Confirmar la otra dirección de entrega
         * @description Solo el asesor que cotizó la cotización, después de hablar con el cliente. Confirmarla otra vez no
         *     cambia nada (12-ux-ui/quote-confirm.md#c4-lo-que-ve-el-asesor).
         */
        post: operations["confirmDeliveryAddress"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/orders/{orderId}/cancellation-requests": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Pedir la cancelación de un pedido
         * @description Solo mientras el pedido está confirmado. Una solicitud abierta por pedido.
         */
        post: operations["requestOrderCancellation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/orders/{orderId}/cancellation-requests/{requestId}/decide": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Aprobar o rechazar una cancelación
         * @description Aprobarla cancela el pedido y devuelve las cajas. Rechazarla exige un motivo.
         */
        post: operations["decideOrderCancellation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/orders/{orderId}/payments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Pagar un pedido por transferencia
         * @description Solo el cliente del pedido, con bank_transfer y sin un pago aprobado. Crea el pago en la pasarela por el
         *     total, en COP y por PSE, y devuelve la dirección de su página de pago. En pruebas, CapySoft Payment Sandbox
         *     (ADR-007). Si hay un intento pendiente, primero lo cancela en la pasarela; si la pasarela ya lo está
         *     procesando, responde payment_in_progress. Si la pasarela no responde, no se guarda nada
         *     (12-ux-ui/quote-confirm.md#c3-pagar-por-transferencia).
         */
        post: operations["startOrderPayment"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/payments/webhooks/{gateway}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * Aviso de la pasarela de pagos
         * @description Público, pero solo acepta avisos con la firma válida: X-Signature es el HMAC-SHA256 en hexadecimal del
         *     cuerpo crudo con el secreto compartido, y se compara en tiempo constante. Un eventId repetido, un aviso
         *     más viejo que el último aplicado del mismo pago (sequence menor) o un paymentId que no conoce se guardan
         *     y se responden 204 sin cambiar nada. Si el monto no es el del pedido, el pago no se aprueba y se registra
         *     el error. La pasarela reintenta lo que no reciba 2xx (12-ux-ui/quote-confirm.md#cómo-se-confirma-y-se-cobra-sin-equivocarse).
         */
        post: operations["receivePaymentWebhook"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/payment-methods": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Formas de pago activas
         * @description Contra entrega y transferencia (Q-013): cash_on_delivery y bank_transfer, que es en línea.
         */
        get: operations["listPaymentMethods"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/business-hours": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** Horario laboral */
        get: operations["getBusinessHours"];
        /** Cambiar el horario laboral */
        put: operations["setBusinessHours"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/non-working-days": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * Días extra sin atención
         * @description Los festivos de Colombia se calculan solos; aquí van los días extra.
         */
        get: operations["listNonWorkingDays"];
        put?: never;
        /** Agregar un día sin atención */
        post: operations["addNonWorkingDay"];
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
        QuoteStatus: "in_review" | "priced" | "ordered" | "cancelled" | "returned_to_cart";
        /** @enum {string} */
        OrderStatus: "confirmed" | "preparing" | "dispatched" | "delivered" | "cancelled" | "rejected_at_delivery";
        Cart: {
            /** @description La sucursal escogida. Null mientras no escoja. */
            branch: components["schemas"]["CartBranch"] | null;
            items: components["schemas"]["CartItem"][];
            /** @description Sin lo que está agotado o ya no está disponible. */
            totalBoxes: number;
            /** @description Null si no hay cajas apartadas. */
            reservationExpiresAt: components["schemas"]["Timestamp"] | null;
            /** @description La hora del servidor al responder. Con ella se calcula el contador, aunque el reloj del equipo esté corrido. */
            serverTime: components["schemas"]["Timestamp"];
            /** @description Lo que este cambio tuvo que ajustar porque no alcanzaban las cajas. Vacío al consultar. */
            adjustments: {
                presentationId: components["schemas"]["Uuid"];
                productName: string;
                previousBoxes: number;
                /** @description 0 = no queda ninguna; el producto sigue en el carrito como sold_out. */
                boxes: number;
            }[];
            /**
             * @description Por qué la cuenta no puede enviar otra solicitud ahora. Null si puede.
             * @enum {string|null}
             */
            submitBlockedBy: "open_quotes_limit" | "daily_cancellations_limit" | null;
            /** @description Cuántas cotizaciones puede cancelar hoy sin quedar esperando hasta mañana para enviar otra. */
            cancellationsLeftToday: number;
        };
        CartBranch: {
            customerId: components["schemas"]["Uuid"];
            agencyId: number;
            address: string;
            municipalityName: string;
            /** @description false si la deshabilitaron, está inactiva o tiene las reservas suspendidas. */
            canReserve: boolean;
        };
        CartItem: {
            presentationId: components["schemas"]["Uuid"];
            /** @example REF-0001 */
            reference: string;
            productSlug: string;
            /** @example Galletas de avena */
            productName: string;
            shortName: string;
            unitsPerBox: number;
            /** Format: uri */
            imageUrl: string | null;
            boxes: number;
            /**
             * @description reserved: cajas apartadas. not_reserved: la reserva venció y hay cajas. sold_out: sin cajas
             *     disponibles en la agencia. unavailable: salió del catálogo.
             * @enum {string}
             */
            status: "reserved" | "not_reserved" | "sold_out" | "unavailable";
            /** @description Hasta cuántas puede poner: las suyas más las disponibles, sin pasar del tope, que cuenta también sus cotizaciones abiertas. */
            maxBoxes: number;
        };
        CartProblem: components["schemas"]["Problem"] & {
            /** @description En stock_not_available: las que puede pedir, contando las que ya tiene apartadas. */
            availableBoxes?: number;
            /** @description En box_limit_exceeded: el tope. */
            maxBoxes?: number;
            /** @description En box_limit_exceeded: las que ya tiene de ese producto en cotizaciones abiertas. */
            boxesInQuotes?: number;
        };
        QuoteSummary: {
            quoteId: components["schemas"]["Uuid"];
            /** @example COT-2026-000123 */
            quoteNumber: string;
            status: components["schemas"]["QuoteStatus"];
            /** @description La sucursal para la que es. */
            branch: {
                customerId: components["schemas"]["Uuid"];
                address: string;
                municipalityName: string;
            };
            totalBoxes: number;
            /** @description Cuántos productos tiene. */
            totalItems?: number;
            /** @description La agencia que la atiende, como estaba al enviarla. */
            agencyId?: number;
            /** @description El nombre del negocio. */
            customerName?: string;
            totalAmount?: components["schemas"]["Money"] | null;
            /** @description El pedido, cuando la cotización ya es pedido. Null si no. */
            orderId?: components["schemas"]["Uuid"] | null;
            /** @example PED-2026-000045 */
            orderNumber?: string | null;
            requestedAt: components["schemas"]["Timestamp"];
            /** @description En revisión: a qué hora se cancela si sigue sin precios (2 horas en horario laboral desde que se envió, aunque la hayan tomado). Null en los demás estados (12-ux-ui/quote-deadlines.md). */
            reviewExpiresAt?: components["schemas"]["Timestamp"] | null;
            /** @description Cotizada: a qué hora se cancela si el cliente no la confirma (2 horas en horario laboral desde que se cotizó). Null en los demás estados. */
            offerExpiresAt?: components["schemas"]["Timestamp"] | null;
        };
        Quote: components["schemas"]["QuoteSummary"] & {
            /** @description Solo el nombre del asesor que la tomó, sin apellido. */
            advisorName?: string | null;
            takenAt?: components["schemas"]["Timestamp"] | null;
            subtotalAmount?: components["schemas"]["Money"] | null;
            taxAmount?: components["schemas"]["Money"] | null;
            /** @description El porcentaje de IVA con que se cotizó, por ejemplo 19.00. En revisión, el que se usará si se cotiza ahora, para que la web calcule mientras el asesor escribe. Null si terminó sin precios. */
            taxRate?: string | null;
            pricedAt?: components["schemas"]["Timestamp"] | null;
            /**
             * @description Por qué se canceló. customer_request la canceló el cliente; review_expired venció sin precios; customer_no_response venció cotizada sin respuesta; customer_inactive y possible_false_order las cancela el asesor (HU-QUO-014). El cliente nunca recibe possible_false_order: para él sale customer_inactive. Null si no está cancelada.
             * @enum {string|null}
             */
            cancelReason?: "customer_request" | "review_expired" | "customer_no_response" | "customer_inactive" | "possible_false_order" | null;
            cancelledAt?: components["schemas"]["Timestamp"] | null;
            /** @description Cuándo el cliente la devolvió al carrito para ajustar las cantidades (HU-QUO-005). Null salvo en returned_to_cart. */
            returnedAt?: components["schemas"]["Timestamp"] | null;
            /** @description true si el cliente lleva 15 minutos sin responder. */
            canCancelForInactivity?: boolean;
            items: {
                quoteItemId: number;
                presentationId: components["schemas"]["Uuid"];
                reference: string;
                /** @description El nombre como estaba al enviarla. */
                description: string;
                unitsPerBox: number;
                boxes: number;
                pricePerBox?: components["schemas"]["Money"] | null;
                lineTotal?: components["schemas"]["Money"] | null;
            }[];
        };
        ConfirmQuote: {
            /**
             * @description Un code activo de listPaymentMethods.
             * @enum {string}
             */
            paymentMethod: "cash_on_delivery" | "bank_transfer";
            /**
             * @description registered_address = la sucursal de la cotización.
             * @enum {string}
             */
            deliveryType: "registered_address" | "other_address";
            /** @description Obligatoria con other_address; se ignora con registered_address. Dato personal. */
            deliveryAddress?: string;
            /** @description Obligatorio con other_address: un municipio que atiende la agencia de la cotización. */
            deliveryMunicipalityId?: number;
            /** @description Opcional, solo con other_address. */
            deliveryNote?: string;
        };
        Message: {
            messageId: components["schemas"]["Uuid"];
            /**
             * @description system: los cambios de estado, que ven las dos personas con el mismo texto.
             * @enum {string}
             */
            senderType: "customer" | "advisor" | "system";
            body: string;
            /** @enum {string|null} */
            quickAction?: "ask" | null;
            /** @description Cuándo lo leyó la otra persona. Null sin leer y en los del sistema. */
            readAt?: components["schemas"]["Timestamp"] | null;
            createdAt: components["schemas"]["Timestamp"];
        };
        Order: {
            orderId: components["schemas"]["Uuid"];
            /** @example PED-2026-000045 */
            orderNumber: string;
            quoteId: components["schemas"]["Uuid"];
            /** @example COT-2026-000124 */
            quoteNumber: string;
            status: components["schemas"]["OrderStatus"];
            /** @description El nombre del negocio. */
            customerName: string;
            /** @description La sucursal de la cotización. */
            branch: {
                customerId: components["schemas"]["Uuid"];
                address: string;
                municipalityName: string;
            };
            /** @description Solo el nombre del asesor que la cotizó, sin apellido. */
            advisorName: string;
            /** @enum {string} */
            paymentMethod: "cash_on_delivery" | "bank_transfer";
            payment: components["schemas"]["OrderPayment"];
            /** @enum {string} */
            deliveryType: "registered_address" | "other_address";
            /** @description Solo con other_address. */
            deliveryAddress?: string | null;
            /** @description Solo con other_address. */
            deliveryMunicipalityName?: string | null;
            deliveryNote?: string | null;
            /** @description true con registered_address; con other_address, cuando el asesor la confirma. */
            deliveryConfirmed: boolean;
            deliveryConfirmedAt?: components["schemas"]["Timestamp"] | null;
            subtotalAmount: components["schemas"]["Money"];
            taxAmount: components["schemas"]["Money"];
            /** @description El porcentaje de IVA de la cotización. */
            taxRate: string;
            totalAmount: components["schemas"]["Money"];
            /** @description Los renglones de la cotización, con sus precios. */
            items: {
                quoteItemId: number;
                presentationId: components["schemas"]["Uuid"];
                reference: string;
                description: string;
                unitsPerBox: number;
                boxes: number;
                pricePerBox: components["schemas"]["Money"];
                lineTotal: components["schemas"]["Money"];
            }[];
            rejectionReason?: string | null;
            history?: {
                status: components["schemas"]["OrderStatus"];
                note?: string | null;
                createdAt: components["schemas"]["Timestamp"];
            }[];
            /** @description Cuándo se confirmó. */
            createdAt: components["schemas"]["Timestamp"];
        };
        OrderPayment: {
            /**
             * @description on_delivery: contra entrega. awaiting: transferencia sin pago aprobado. paid: tiene un pago aprobado.
             * @enum {string}
             */
            state: "on_delivery" | "awaiting" | "paid";
            /**
             * @description El último intento en la pasarela; con él la web dice qué pasó. Null si no hay intentos.
             * @enum {string|null}
             */
            lastAttemptStatus: "pending" | "approved" | "declined" | "failed" | "cancelled" | "refunded" | null;
            paidAt: components["schemas"]["Timestamp"] | null;
        };
        /** @description El aviso de CapySoft Payment Sandbox 1.1 o posterior. Se acepta con campos de más. */
        PaymentWebhook: {
            /**
             * Format: uuid
             * @description Único por aviso: con él se descartan los repetidos.
             */
            eventId: string;
            /** @example payment.approved */
            event: string;
            paymentId: string;
            /** @description Consecutivo del aviso dentro del pago. */
            sequence: number;
            /** @enum {string} */
            status: "PENDING" | "PROCESSING" | "APPROVED" | "DECLINED" | "FAILED" | "CANCELLED" | "REFUNDED";
            amount: number;
            /** @example COP */
            currency: string;
            /** Format: date-time */
            timestamp: string;
        };
        CancellationRequest: {
            requestId: number;
            /** @enum {string} */
            status: "pending" | "approved" | "rejected";
            reason: string;
            decisionNote?: string | null;
            createdAt: components["schemas"]["Timestamp"];
        };
        BusinessHours: {
            /** @description Null = para todas (por confirmar si cambia por agencia). */
            agencyId?: number | null;
            slots: {
                dayOfWeek: number;
                /** @example 07:30 */
                opensAt: string;
                /** @example 11:30 */
                closesAt: string;
            }[];
        };
        NonWorkingDay: {
            day: components["schemas"]["Date"];
            /** @example Inventario anual */
            description: string;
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
        /**
         * @description Pesos colombianos como texto con dos decimales, para no perder precisión.
         * @example 550000.00
         */
        Money: string;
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
        /**
         * Format: date
         * @example 2026-11-23
         */
        Date: string;
    };
    responses: {
        /**
         * @description quote_already_taken (otro asesor la tomó; advisorName dice quién), quote_closed (ya terminó; quoteStatus
         *     dice en qué quedó) o quote_not_in_review (ya está cotizada).
         */
        QuoteTaken: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"] & {
                    advisorName?: string;
                    quoteStatus?: components["schemas"]["QuoteStatus"];
                };
            };
        };
        /**
         * @description stock_not_available (con availableBoxes), branch_required (no ha escogido sucursal),
         *     registration_not_approved (su negocio no está aprobado) o branch_cannot_reserve (la sucursal está
         *     deshabilitada o inactiva, o tiene las reservas suspendidas; detail dice cuál).
         */
        CartConflict: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["CartProblem"];
            };
        };
        /**
         * @description cart_empty (no hay nada que enviar), cart_not_available (algo no alcanza, se agotó o salió del
         *     catálogo), open_quotes_limit (ya tiene 2 abiertas), daily_cancellations_limit (llegó al límite de
         *     cancelaciones del día) o los de la sucursal: branch_required, registration_not_approved y
         *     branch_cannot_reserve.
         */
        SubmitConflict: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"];
            };
        };
        /** @description chat_closed. La cotización terminó o nadie la ha tomado; quoteStatus dice en qué está. El mensaje no se guarda. */
        ChatClosed: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"] & {
                    quoteStatus?: components["schemas"]["QuoteStatus"];
                };
            };
        };
        /**
         * @description quote_closed (ya terminó; quoteStatus dice en qué quedó) o los del asesor: customer_not_asked (no
         *     hay un mensaje suyo sin contestar: no ha escrito, o el cliente ya respondió) y
         *     customer_not_inactive (no han pasado los 15 minutos; cancellableAt dice desde cuándo puede). En
         *     todos, nada cambia.
         */
        CancelConflict: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"] & {
                    quoteStatus?: components["schemas"]["QuoteStatus"];
                    /**
                     * Format: date-time
                     * @description Solo con customer_not_inactive.
                     */
                    cancellableAt?: string;
                };
            };
        };
        /**
         * @description quote_closed (ya terminó; quoteStatus dice en qué quedó), cart_not_empty (el carrito tiene
         *     productos: el cliente lo envía o lo vacía primero) o los de la sucursal: registration_not_approved
         *     y branch_cannot_reserve. En todos, nada cambia.
         */
        ReturnToCartConflict: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["Problem"] & {
                    quoteStatus?: components["schemas"]["QuoteStatus"];
                };
            };
        };
        /** @description box_limit_exceeded (con maxBoxes y boxesInQuotes) o cart_full. */
        CartLimit: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/problem+json": components["schemas"]["CartProblem"];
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
        /** @description La petición está mal formada. */
        BadRequest: {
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
    };
    parameters: {
        QuoteId: components["schemas"]["Uuid"];
        OrderId: components["schemas"]["Uuid"];
        PresentationId: components["schemas"]["Uuid"];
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
        /** @description Versión del recurso, para mandarla después en If-Match. */
        ETag: string;
        /** @description Segundos que hay que esperar. */
        RetryAfter: number;
        /** @description Ruta del recurso creado. */
        Location: string;
    };
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    getMyCart: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Carrito con su sucursal, sus ítems y el vencimiento de la reserva. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Cart"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
        };
    };
    setCartBranch: {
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
                "application/json": {
                    customerId: components["schemas"]["Uuid"];
                };
            };
        };
        responses: {
            /** @description Carrito para la sucursal nueva. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Cart"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["CartConflict"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    clearCart: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Carrito vacío. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Cart"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    setCartItem: {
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
                "application/json": {
                    boxes: number;
                };
            };
        };
        responses: {
            /** @description Carrito actualizado. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Cart"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["CartConflict"];
            412: components["responses"]["PreconditionFailed"];
            422: components["responses"]["CartLimit"];
            428: components["responses"]["PreconditionRequired"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    removeCartItem: {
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
        requestBody?: never;
        responses: {
            /** @description Carrito actualizado. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Cart"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    reserveCart: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Carrito con las cajas apartadas. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Cart"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["CartConflict"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    submitCart: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Cotización creada. */
            201: {
                headers: {
                    Location: components["headers"]["Location"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Quote"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["SubmitConflict"];
            412: components["responses"]["PreconditionFailed"];
            428: components["responses"]["PreconditionRequired"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    listQuotes: {
        parameters: {
            query?: {
                status?: components["schemas"]["QuoteStatus"];
                /** @description Solo el personal: pending = sin tomar de mi agencia; mine = las que tomé. */
                view?: "pending" | "mine";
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
            /** @description Cotizaciones. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["QuoteSummary"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
        };
    };
    getQuote: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                quoteId: components["parameters"]["QuoteId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description La cotización con sus renglones y plazos. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Quote"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    takeQuote: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                quoteId: components["parameters"]["QuoteId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Cotización tomada. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Quote"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["QuoteTaken"];
        };
    };
    releaseQuote: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                quoteId: components["parameters"]["QuoteId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Cotización devuelta a pendientes. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Quote"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["QuoteTaken"];
        };
    };
    priceQuote: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                quoteId: components["parameters"]["QuoteId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    items: {
                        quoteItemId: number;
                        pricePerBox: components["schemas"]["Money"];
                    }[];
                };
            };
        };
        responses: {
            /** @description Cotización cotizada. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Quote"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["QuoteTaken"];
            412: components["responses"]["PreconditionFailed"];
            /** @description invalid_prices. Falta un renglón, sobra uno, se repite, o un precio no es mayor que cero o trae centavos; detail dice cuál. */
            422: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
            428: components["responses"]["PreconditionRequired"];
        };
    };
    cancelQuote: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                quoteId: components["parameters"]["QuoteId"];
            };
            cookie?: never;
        };
        requestBody?: {
            content: {
                "application/json": {
                    /**
                     * @description Solo el cliente, y es opcional.
                     * @enum {string}
                     */
                    motive?: "wrong_order" | "not_needed" | "slow_response" | "other";
                    /**
                     * @description Solo el asesor, y es obligatorio para él (HU-QUO-014).
                     * @enum {string}
                     */
                    reason?: "customer_inactive" | "possible_false_order";
                    /** @description Solo el asesor y solo con possible_false_order. Queda en la incidencia del cliente; el cliente no la ve. */
                    note?: string;
                };
            };
        };
        responses: {
            /** @description Cotización cancelada. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Quote"];
                };
            };
            /**
             * @description validation_failed. El asesor sin reason, con motive, o con note y customer_inactive; el
             *     cliente con reason o note.
             */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
            401: components["responses"]["Unauthorized"];
            /** @description forbidden. La cotización la tomó otro asesor, o nadie. */
            403: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
            404: components["responses"]["NotFound"];
            409: components["responses"]["CancelConflict"];
        };
    };
    returnQuoteToCart: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                quoteId: components["parameters"]["QuoteId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Productos de vuelta en el carrito, con reserva nueva de 5 minutos. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Cart"];
                };
            };
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["ReturnToCartConflict"];
        };
    };
    confirmQuote: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                quoteId: components["parameters"]["QuoteId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ConfirmQuote"];
            };
        };
        responses: {
            /** @description Pedido creado. */
            201: {
                headers: {
                    Location: components["headers"]["Location"];
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Order"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            /** @description quote_not_priced. No está cotizada: quoteStatus dice en qué quedó y, si ya es pedido, orderId dice cuál. */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"] & {
                        quoteStatus?: components["schemas"]["QuoteStatus"];
                        orderId?: components["schemas"]["Uuid"];
                    };
                };
            };
            /**
             * @description invalid_payment_method (no existe o no está activa) o invalid_delivery (otra dirección sin dirección o
             *     sin municipio, o un municipio que la agencia no atiende); detail dice cuál.
             */
            422: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
        };
    };
    listQuoteMessages: {
        parameters: {
            query?: {
                limit?: components["parameters"]["Limit"];
                /** @description Cursor de la página anterior. */
                after?: components["parameters"]["After"];
            };
            header?: never;
            path: {
                quoteId: components["parameters"]["QuoteId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Mensajes, los más nuevos primero. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Message"][];
                    } & components["schemas"]["CursorInfo"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    sendQuoteMessage: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                quoteId: components["parameters"]["QuoteId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /** @description Sin contar los espacios del inicio y del final; vacío o de más responde 400 validation_failed. */
                    body: string;
                    /**
                     * @description Solo las preguntas listas del cliente. cancel_order llega con HU-QUO-010.
                     * @enum {string}
                     */
                    quickAction?: "ask";
                };
            };
        };
        responses: {
            /** @description Mensaje guardado. */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Message"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["ChatClosed"];
            429: components["responses"]["TooManyRequests"];
        };
    };
    markQuoteMessagesRead: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                quoteId: components["parameters"]["QuoteId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Marcados como leídos. */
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
    listOrders: {
        parameters: {
            query?: {
                status?: components["schemas"]["OrderStatus"];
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
            /** @description Pedidos. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["Order"][];
                        page: components["schemas"]["PageInfo"];
                    };
                };
            };
            401: components["responses"]["Unauthorized"];
        };
    };
    getOrder: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                orderId: components["parameters"]["OrderId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description El pedido con su pago, sus renglones y su historial de estados. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Order"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
        };
    };
    advanceOrderStatus: {
        parameters: {
            query?: never;
            header: {
                /** @description La versión que se leyó en el ETag. Si cambió, la respuesta es 412. */
                "If-Match": components["parameters"]["IfMatch"];
            };
            path: {
                orderId: components["parameters"]["OrderId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /** @enum {string} */
                    status: "preparing" | "dispatched" | "delivered";
                    note?: string;
                };
            };
        };
        responses: {
            /** @description Estado cambiado. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            409: components["responses"]["Conflict"];
            412: components["responses"]["PreconditionFailed"];
        };
    };
    rejectAtDelivery: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                orderId: components["parameters"]["OrderId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    reason: string;
                };
            };
        };
        responses: {
            /** @description Rechazo registrado. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    confirmDeliveryAddress: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                orderId: components["parameters"]["OrderId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Dirección confirmada. */
            200: {
                headers: {
                    ETag: components["headers"]["ETag"];
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Order"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            /** @description not_other_address. El pedido va a la dirección registrada; no hay nada que confirmar. */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
        };
    };
    requestOrderCancellation: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                orderId: components["parameters"]["OrderId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    reason: string;
                };
            };
        };
        responses: {
            /** @description Solicitud creada. */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["CancellationRequest"];
                };
            };
            409: components["responses"]["Conflict"];
        };
    };
    decideOrderCancellation: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                orderId: components["parameters"]["OrderId"];
                requestId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /** @enum {string} */
                    decision: "approved" | "rejected";
                    note?: string;
                };
            };
        };
        responses: {
            /** @description Decisión registrada. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            409: components["responses"]["Conflict"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    startOrderPayment: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                orderId: components["parameters"]["OrderId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Pago iniciado. */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        /** @description El identificador que da la pasarela. */
                        paymentId: string;
                        /**
                         * Format: uri
                         * @description La página de pago de la pasarela.
                         */
                        redirectUrl: string;
                    };
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            /**
             * @description order_already_paid (ya tiene un pago aprobado), payment_in_progress (la pasarela está procesando un
             *     intento) o not_an_online_payment (el pedido es contra entrega).
             */
            409: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
            /** @description payment_gateway_unavailable. La pasarela no respondió o respondió con error; se puede intentar otra vez. */
            502: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/problem+json": components["schemas"]["Problem"];
                };
            };
        };
    };
    receivePaymentWebhook: {
        parameters: {
            query?: never;
            header: {
                "X-Signature": string;
            };
            path: {
                gateway: "capysoft_sandbox";
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PaymentWebhook"];
            };
        };
        responses: {
            /** @description Aviso recibido: aplicado, repetido o viejo. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthorized"];
            404: components["responses"]["NotFound"];
        };
    };
    listPaymentMethods: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Formas de pago activas. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: {
                            /** @example cash_on_delivery */
                            code: string;
                            /** @example Contra entrega */
                            name: string;
                            /** @description true = se paga en línea con la pasarela. */
                            isOnline: boolean;
                        }[];
                    };
                };
            };
            401: components["responses"]["Unauthorized"];
        };
    };
    getBusinessHours: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Turnos por día. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["BusinessHours"];
                };
            };
            403: components["responses"]["Forbidden"];
        };
    };
    setBusinessHours: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BusinessHours"];
            };
        };
        responses: {
            /** @description Horario cambiado. */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            403: components["responses"]["Forbidden"];
            422: components["responses"]["UnprocessableEntity"];
        };
    };
    listNonWorkingDays: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Días sin atención. */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": {
                        items: components["schemas"]["NonWorkingDay"][];
                    };
                };
            };
            403: components["responses"]["Forbidden"];
        };
    };
    addNonWorkingDay: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["NonWorkingDay"];
            };
        };
        responses: {
            /** @description Día agregado. */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            409: components["responses"]["Conflict"];
        };
    };
}
