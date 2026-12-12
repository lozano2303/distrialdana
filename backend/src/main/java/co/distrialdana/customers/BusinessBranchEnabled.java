package co.distrialdana.customers;

import java.util.UUID;

/**
 * Un administrador volvió a habilitar una sucursal (02-domain/domain-events.md, HU-CUS-007). Lo escucha Notificaciones
 * para avisarle al cliente.
 */
public record BusinessBranchEnabled(UUID eventId, UUID registrationId, UUID userId, UUID enabledBy, String address) {

	public static BusinessBranchEnabled of(UUID registrationId, UUID userId, UUID enabledBy, String address) {
		return new BusinessBranchEnabled(UUID.randomUUID(), registrationId, userId, enabledBy, address);
	}

}
