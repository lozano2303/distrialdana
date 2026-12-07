package co.distrialdana.erp.application;

import java.util.Collection;
import java.util.Map;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.erp.domain.Place;

/** Las agencias y los municipios de la plataforma, para traducir los nombres del ERP. */
@SecondaryPort
public interface PlaceDirectory {

	/** El id de cada agencia por el nombre como viene; los que no existen no aparecen. */
	Map<String, Integer> agencies(Collection<String> names);

	/** El id de cada municipio; los que no existen no aparecen. */
	Map<Place, Integer> municipalities(Collection<Place> places);

}
