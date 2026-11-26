package co.distrialdana.locations;

import java.util.UUID;

/**
 * Un municipio cambió de agencia (02-domain/domain-events.md). Lo escucharán Clientes y Mercadeo para revisar los clientes
 * y las rutas de ese municipio.
 *
 * @param previousAgencyId la agencia que lo atendía, o null si estaba fuera de cobertura
 * @param agencyId la agencia que lo atiende ahora, o null si quedó fuera de cobertura
 * @param changedBy el administrador que hizo el cambio
 */
public record AgencyCoverageChanged(int municipalityId, Integer previousAgencyId, Integer agencyId, UUID changedBy) {
}
