package co.distrialdana.customers;

import java.util.UUID;

/**
 * Se aprobó un cambio que pidió el cliente (02-domain/domain-events.md, HU-CUS-005). Notificaciones le avisa.
 *
 * @param changeType main_info, branch_update o new_branch
 * @param address la dirección que quedó en la sucursal; null en la información principal
 */
public record BusinessChangeApproved(UUID eventId, UUID changeId, UUID registrationId, UUID userId, UUID approvedBy,
		String changeType, String address) {

	public static BusinessChangeApproved of(UUID changeId, UUID registrationId, UUID userId, UUID approvedBy,
			String changeType, String address) {
		return new BusinessChangeApproved(UUID.randomUUID(), changeId, registrationId, userId, approvedBy, changeType,
				address);
	}

}
