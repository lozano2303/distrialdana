package co.distrialdana.customers;

import java.util.UUID;

/**
 * Un revisor rechazó el registro del negocio o retiró uno aprobado (02-domain/domain-events.md, HU-CUS-002 CA9). Lo
 * escucha Notificaciones para avisarle al cliente, con el motivo.
 *
 * @param revoked true si estaba aprobado y se retiró
 */
public record BusinessRegistrationRejected(UUID eventId, UUID registrationId, UUID userId, UUID rejectedBy,
		String businessName, String note, boolean revoked) {

	public static BusinessRegistrationRejected of(UUID registrationId, UUID userId, UUID rejectedBy,
			String businessName, String note, boolean revoked) {
		return new BusinessRegistrationRejected(UUID.randomUUID(), registrationId, userId, rejectedBy, businessName,
				note, revoked);
	}

}
