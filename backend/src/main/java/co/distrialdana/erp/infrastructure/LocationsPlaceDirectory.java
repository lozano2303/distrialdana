package co.distrialdana.erp.infrastructure;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import co.distrialdana.erp.application.PlaceDirectory;
import co.distrialdana.erp.domain.Place;
import co.distrialdana.locations.Agencies;
import co.distrialdana.locations.Municipalities;
import co.distrialdana.locations.Municipalities.PlaceName;

/** Las agencias y los municipios de locations, por su interfaz pública. */
@Component
class LocationsPlaceDirectory implements PlaceDirectory {

	private final Agencies agencies;

	private final Municipalities municipalities;

	LocationsPlaceDirectory(Agencies agencies, Municipalities municipalities) {
		this.agencies = agencies;
		this.municipalities = municipalities;
	}

	@Override
	public Map<String, Integer> agencies(Collection<String> names) {
		return agencies.idsByName(names);
	}

	@Override
	public Map<Place, Integer> municipalities(Collection<Place> places) {
		Map<Place, Integer> ids = new HashMap<>();
		municipalities.idsByName(places.stream().map(place -> new PlaceName(place.municipality(), place.department()))
			.toList())
			.forEach((name, id) -> ids.put(new Place(name.municipality(), name.department()), id));
		return ids;
	}

}
