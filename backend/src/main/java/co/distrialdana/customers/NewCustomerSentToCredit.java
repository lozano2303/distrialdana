package co.distrialdana.customers;

import java.util.UUID;

/**
 * El revisor vio que el negocio no está en el ERP y lo pasó a cartera (02-domain/domain-events.md, HU-CUS-002 CA7).
 * Notificaciones les avisa a todos los de cartera que hay un cliente por crear (Q-054).
 */
public record NewCustomerSentToCredit(UUID eventId, UUID registrationId, UUID userId, String businessName,
		UUID sentBy) {

	public static NewCustomerSentToCredit of(UUID registrationId, UUID userId, String businessName, UUID sentBy) {
		return new NewCustomerSentToCredit(UUID.randomUUID(), registrationId, userId, businessName, sentBy);
	}

}
