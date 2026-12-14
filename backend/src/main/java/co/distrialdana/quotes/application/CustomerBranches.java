package co.distrialdana.quotes.application;

import java.util.List;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.Branch;

/** Las sucursales de una cuenta, que son de customers. */
@SecondaryPort
public interface CustomerBranches {

	/** Vacío si su negocio no está aprobado. */
	List<Branch> of(UUID userId);

}
