package co.distrialdana.locations.web;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Lo que cambia de una agencia: lo que no viene queda como está. */
record AgencyPatchRequest(@Size(min = 1, max = 80) @Pattern(regexp = ".*\\S.*") String name, Integer municipalityId,
		Boolean isHeadquarters, Boolean isActive) {
}
