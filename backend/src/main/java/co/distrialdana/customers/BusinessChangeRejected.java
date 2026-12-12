package co.distrialdana.customers;

import java.util.UUID;

/**
 * Se rechazó un cambio que pidió el cliente (02-domain/domain-events.md, HU-CUS-005). Notificaciones le avisa, con el
 * motivo.
 *
 * @param changeType main_info, branch_update o new_branch
 * @param address la dirección que pedía para la sucursal; null en la información principal
 */
public record BusinessChangeRejected(UUID eventId, UUID changeId, UUID registrationId, UUID userId, UUID rejectedBy,
		String changeType, String address, String note) {

	public static BusinessChangeRejected of(UUID changeId, UUID registrationId, UUID userId, UUID rejectedBy,
			String changeType, String address, String note) {
		return new BusinessChangeRejected(UUID.randomUUID(), changeId, registrationId, userId, rejectedBy, changeType,
				address, note);
	}

}
