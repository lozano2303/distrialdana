package co.distrialdana.locations.web;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Todos los municipios que atiende la agencia: los que no vengan dejan de ser suyos. */
record CoverageRequest(@NotNull @Size(max = 1200) List<@NotNull Integer> municipalityIds) {

	CoverageRequest {
		// Sin List.copyOf: un null en la lista lo rechaza la validación con 400, no un error al leer el JSON
		municipalityIds = municipalityIds == null ? null : Collections.unmodifiableList(new ArrayList<>(municipalityIds));
	}

}
