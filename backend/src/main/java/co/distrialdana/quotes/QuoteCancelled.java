package co.distrialdana.quotes;

import java.util.UUID;

/**
 * La cotización se canceló: la canceló el cliente (HU-QUO-006), y Notificaciones le avisa al asesor si alguno la había
 * tomado; o el asesor que la tomó (HU-QUO-014), y le avisa al cliente.
 *
 * @param advisorId null si nadie la había tomado
 * @param customerId la sucursal para la que era
 * @param customerUserId la cuenta que la envió
 * @param advisorReason customer_inactive o possible_false_order; null si la canceló el cliente
 * @param note lo que vio el asesor, solo con possible_false_order; null si no escribió nada
 */
public record QuoteCancelled(UUID eventId, UUID quoteId, String quoteNumber, String businessName, UUID advisorId,
		UUID customerId, UUID customerUserId, String advisorReason, String note) {
}
