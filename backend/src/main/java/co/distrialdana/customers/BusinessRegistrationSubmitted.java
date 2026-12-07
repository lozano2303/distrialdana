package co.distrialdana.customers;

import java.util.Set;
import java.util.UUID;

/**
 * Un cliente envió el registro de su negocio (02-domain/domain-events.md, HU-CUS-002). Notificaciones les avisa a los
 * asesores comerciales y administradores de su agencia, y a los que no tienen agencia (Q-054).
 *
 * @param eventId para que el mismo evento no genere dos veces el aviso
 * @param municipalityIds los municipios de sus sucursales; de ellos sale la agencia
 */
public record BusinessRegistrationSubmitted(UUID eventId, UUID registrationId, UUID userId, String businessName,
		Set<Integer> municipalityIds) {

	public BusinessRegistrationSubmitted {
		municipalityIds = Set.copyOf(municipalityIds);
	}

	public static BusinessRegistrationSubmitted of(UUID registrationId, UUID userId, String businessName,
			Set<Integer> municipalityIds) {
		return new BusinessRegistrationSubmitted(UUID.randomUUID(), registrationId, userId, businessName,
				municipalityIds);
	}

}
