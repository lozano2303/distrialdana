package co.distrialdana.quotes.infrastructure;

import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;

import co.distrialdana.locations.Municipalities;
import co.distrialdana.quotes.application.Places;

/** Los municipios, desde locations. */
@Component
class LocationPlaces implements Places {

	private final Municipalities municipalities;

	LocationPlaces(Municipalities municipalities) {
		this.municipalities = municipalities;
	}

	@Override
	public Set<Integer> servedBy(int agencyId) {
		return municipalities.servedBy(agencyId);
	}

	@Override
	public String name(int municipalityId) {
		return municipalities.names(List.of(municipalityId)).getOrDefault(municipalityId, "");
	}

}
