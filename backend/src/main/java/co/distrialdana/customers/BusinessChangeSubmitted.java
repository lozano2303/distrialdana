package co.distrialdana.customers;

import java.util.Set;
import java.util.UUID;

/**
 * Un cliente pidió cambiar su negocio aprobado o agregar una sucursal (02-domain/domain-events.md, HU-CUS-005).
 * Notificaciones les avisa a los mismos revisores de un registro.
 *
 * @param eventId para que el mismo evento no genere dos veces el aviso
 * @param municipalityIds el municipio de la sucursal o, en la información principal, los de todas
 */
public record BusinessChangeSubmitted(UUID eventId, UUID changeId, UUID registrationId, UUID userId,
		String businessName, Set<Integer> municipalityIds) {

	public BusinessChangeSubmitted {
		municipalityIds = Set.copyOf(municipalityIds);
	}

	public static BusinessChangeSubmitted of(UUID changeId, UUID registrationId, UUID userId, String businessName,
			Set<Integer> municipalityIds) {
		return new BusinessChangeSubmitted(UUID.randomUUID(), changeId, registrationId, userId, businessName,
				municipalityIds);
	}

}
