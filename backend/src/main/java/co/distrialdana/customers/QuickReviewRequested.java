package co.distrialdana.customers;

import java.util.Set;
import java.util.UUID;

/**
 * Un cliente sin aprobar quiere comprar ya y pidió la verificación rápida (HU-CUS-002 CA4). Notificaciones les avisa al
 * instante a los revisores de su agencia y a los que no tienen agencia (Q-054). Se publica una sola vez por registro.
 *
 * @param eventId para que el mismo evento no genere dos veces el aviso
 * @param municipalityIds los municipios de sus sucursales; de ellos sale la agencia
 */
public record QuickReviewRequested(UUID eventId, UUID registrationId, UUID userId, String businessName,
		Set<Integer> municipalityIds) {

	public QuickReviewRequested {
		municipalityIds = Set.copyOf(municipalityIds);
	}

	public static QuickReviewRequested of(UUID registrationId, UUID userId, String businessName,
			Set<Integer> municipalityIds) {
		return new QuickReviewRequested(UUID.randomUUID(), registrationId, userId, businessName, municipalityIds);
	}

}
