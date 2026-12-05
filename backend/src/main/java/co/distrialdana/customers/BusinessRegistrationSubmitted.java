package co.distrialdana.customers;

import java.util.Set;
import java.util.UUID;

/**
 * Un cliente envió el registro de su negocio (02-domain/domain-events.md, HU-CUS-002). Lo escuchará Notificaciones
 * para ponerlo en la lista de los revisores de su agencia.
 *
 * @param municipalityIds los municipios de sus sucursales; de ellos sale la agencia
 */
public record BusinessRegistrationSubmitted(UUID registrationId, UUID userId, Set<Integer> municipalityIds) {

	public BusinessRegistrationSubmitted {
		municipalityIds = Set.copyOf(municipalityIds);
	}

}
