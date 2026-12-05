package co.distrialdana.customers;

import java.util.UUID;

/**
 * Un revisor o cartera aprobó el registro del negocio (02-domain/domain-events.md, HU-CUS-002 CA10). Lo escucha
 * Notificaciones para avisarle al cliente que ya puede comprar. {@code eventId}: si el Outbox lo entrega dos veces, el
 * aviso no se repite.
 */
public record BusinessRegistrationApproved(UUID eventId, UUID registrationId, UUID userId, UUID approvedBy,
		String businessName) {

	public static BusinessRegistrationApproved of(UUID registrationId, UUID userId, UUID approvedBy,
			String businessName) {
		return new BusinessRegistrationApproved(UUID.randomUUID(), registrationId, userId, approvedBy, businessName);
	}

}
