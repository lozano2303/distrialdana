package co.distrialdana.customers;

import java.util.UUID;

/**
 * Un administrador levantó la suspensión de las reservas (02-domain/domain-events.md, HU-CUS-003). Lo escucha
 * Notificaciones para avisarle al cliente. No lleva la nota: el cliente no la ve.
 *
 * @param userId la cuenta del negocio; null si el cliente ya no está unido a un negocio aprobado
 */
public record CustomerReservationsRestored(UUID eventId, UUID customerId, UUID userId, UUID liftedBy) {

	public static CustomerReservationsRestored of(UUID customerId, UUID userId, UUID liftedBy) {
		return new CustomerReservationsRestored(UUID.randomUUID(), customerId, userId, liftedBy);
	}

}
