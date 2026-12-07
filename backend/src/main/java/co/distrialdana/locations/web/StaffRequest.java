package co.distrialdana.locations.web;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Todo el personal de la agencia: quien no venga queda sin agencia. */
record StaffRequest(@NotNull @Size(max = 200) List<@NotNull UUID> userIds) {

	StaffRequest {
		// Sin List.copyOf: un null en la lista lo rechaza la validación con 400, no un error al leer el JSON
		userIds = userIds == null ? null : Collections.unmodifiableList(new ArrayList<>(userIds));
	}

}
