package co.distrialdana.locations.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Para crear una agencia. Sin isHeadquarters, no es la sede principal. */
record AgencyRequest(@NotBlank @Size(max = 80) String name, @NotNull Integer municipalityId,
		Boolean isHeadquarters) {
}
