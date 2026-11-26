package co.distrialdana.security.web;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de PATCH /me/profile (ProfileUpdate en el contrato). Un campo que no llega no cambia; {@code ""} borra el
 * teléfono o el documento. El nombre y el apellido no se pueden dejar vacíos.
 */
record ProfileUpdateRequest(
		@Size(max = 80, message = "Máximo 80 caracteres.") @Pattern(regexp = ".*\\S.*", message = "Escribe tu nombre.") String firstName,
		@Size(max = 80, message = "Máximo 80 caracteres.") @Pattern(regexp = ".*\\S.*", message = "Escribe tu apellido.") String lastName,
		@Pattern(regexp = "^(|CC|CE|NIT|PP|cc|ce|nit|pp)$", message = "El tipo es CC, CE, NIT o PP.") String documentType,
		@Size(max = 20, message = "Máximo 20 caracteres.") String documentNumber,
		@Pattern(regexp = "^(|\\+?[0-9 ()-]{7,20})$", message = "El teléfono no es válido.") String phone) {

	@Override
	public String toString() {
		return "ProfileUpdateRequest[]";
	}

}
