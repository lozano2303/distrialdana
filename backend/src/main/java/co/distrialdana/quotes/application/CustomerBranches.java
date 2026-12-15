package co.distrialdana.quotes.application;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.Branch;

/** Las sucursales de una cuenta, que son de customers. */
@SecondaryPort
public interface CustomerBranches {

	/** Vacío si su negocio no está aprobado. */
	List<Branch> of(UUID userId);

	/** Cómo se llaman esas sucursales de la cuenta, aunque ya no puedan pedir. Las que no encuentra no salen. */
	Map<UUID, BranchName> names(UUID userId, Set<UUID> customerIds);

	/** El nombre de una sucursal en lo que ya se pidió. */
	record BranchName(String businessName, String address, String municipalityName) {
	}

}
