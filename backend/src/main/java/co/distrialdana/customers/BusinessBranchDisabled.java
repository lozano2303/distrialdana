package co.distrialdana.customers;

import java.util.UUID;

/**
 * Un administrador deshabilitó una sucursal (02-domain/domain-events.md, HU-CUS-007). Lo escucha Notificaciones para
 * avisarle al cliente, con el motivo. {@code eventId}: si el Outbox lo entrega dos veces, el aviso no se repite.
 */
public record BusinessBranchDisabled(UUID eventId, UUID registrationId, UUID userId, UUID disabledBy, String address,
		String reason) {

	public static BusinessBranchDisabled of(UUID registrationId, UUID userId, UUID disabledBy, String address,
			String reason) {
		return new BusinessBranchDisabled(UUID.randomUUID(), registrationId, userId, disabledBy, address, reason);
	}

}
