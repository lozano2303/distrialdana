package co.distrialdana.customers;

import java.util.Set;
import java.util.UUID;

/**
 * La plataforma suspendió las reservas de un negocio por posibles órdenes falsas (02-domain/domain-events.md,
 * HU-CUS-003). Lo escucha Notificaciones para avisarles a los administradores. {@code eventId}: si el Outbox lo entrega
 * dos veces, el aviso no se repite.
 *
 * @param customerId la sucursal en la que llegó al límite
 * @param agencyIds las agencias que atienden sus sucursales
 * @param count cuántas posibles órdenes falsas, en los últimos {@code days} días
 */
public record CustomerReservationsSuspended(UUID eventId, UUID customerId, String businessName, Set<Integer> agencyIds,
		int count, long days) {

	public CustomerReservationsSuspended {
		agencyIds = Set.copyOf(agencyIds);
	}

	public static CustomerReservationsSuspended of(UUID customerId, String businessName, Set<Integer> agencyIds,
			int count, long days) {
		return new CustomerReservationsSuspended(UUID.randomUUID(), customerId, businessName, agencyIds, count, days);
	}

}
