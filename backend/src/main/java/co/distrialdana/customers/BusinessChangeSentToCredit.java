package co.distrialdana.customers;

import java.util.UUID;

/**
 * La sucursal nueva que pidió un cliente no está en el ERP y pasó a cartera (02-domain/domain-events.md, HU-CUS-005).
 * Notificaciones les avisa a todos los de cartera.
 */
public record BusinessChangeSentToCredit(UUID eventId, UUID changeId, UUID registrationId, UUID userId,
		String businessName, UUID sentBy) {

	public static BusinessChangeSentToCredit of(UUID changeId, UUID registrationId, UUID userId, String businessName,
			UUID sentBy) {
		return new BusinessChangeSentToCredit(UUID.randomUUID(), changeId, registrationId, userId, businessName, sentBy);
	}

}
