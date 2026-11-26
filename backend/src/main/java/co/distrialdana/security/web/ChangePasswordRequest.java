package co.distrialdana.security.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Cuerpo de POST /me/password: la contraseña actual y la nueva (12 a 128 caracteres). */
record ChangePasswordRequest(
		@NotNull(message = "Escribe tu contraseña actual.")
		@Size(max = 128, message = "La contraseña tiene máximo 128 caracteres.") String currentPassword,
		@NotNull(message = "Escribe la contraseña nueva.")
		@Size(min = 12, max = 128, message = "La contraseña debe tener entre 12 y 128 caracteres.") String newPassword) {

	@Override
	public String toString() {
		return "ChangePasswordRequest[]";
	}

}
