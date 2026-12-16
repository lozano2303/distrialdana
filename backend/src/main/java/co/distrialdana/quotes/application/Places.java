package co.distrialdana.quotes.application;

import java.util.Set;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Los municipios, que son de locations. */
@SecondaryPort
public interface Places {

	/** Los municipios que atiende una agencia. */
	Set<Integer> servedBy(int agencyId);

	/** Cómo se llama un municipio; vacío si no existe. */
	String name(int municipalityId);

}
