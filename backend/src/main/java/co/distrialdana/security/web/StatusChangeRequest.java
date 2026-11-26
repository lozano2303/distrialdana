package co.distrialdana.security.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Cuerpo de POST /users/{userId}/status: el estado nuevo y el motivo, que queda en el historial. */
record StatusChangeRequest(
		@NotNull(message = "Elige el estado.")
		@Pattern(regexp = "^(active|suspended|inactive)$", message = "El estado es active, suspended o inactive.") String status,
		@NotBlank(message = "Escribe el motivo.") @Size(max = 150, message = "Máximo 150 caracteres.") String reason) {
}
