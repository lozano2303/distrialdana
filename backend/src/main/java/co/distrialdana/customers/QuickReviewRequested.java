package co.distrialdana.customers;

import java.util.Set;
import java.util.UUID;

/**
 * Un cliente sin aprobar quiere comprar ya y pidió la verificación rápida (HU-CUS-002 CA4). Lo escuchará
 * Notificaciones para avisar al instante a los revisores de su agencia. Se publica una sola vez por registro.
 *
 * @param municipalityIds los municipios de sus sucursales; de ellos sale la agencia
 */
public record QuickReviewRequested(UUID registrationId, UUID userId, Set<Integer> municipalityIds) {

	public QuickReviewRequested {
		municipalityIds = Set.copyOf(municipalityIds);
	}

}
