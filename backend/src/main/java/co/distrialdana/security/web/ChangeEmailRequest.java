package co.distrialdana.security.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Cuerpo de POST /me/email: el correo nuevo y la contraseña actual. */
record ChangeEmailRequest(
		@NotBlank(message = "Escribe el correo nuevo.") @Email(message = "El correo no es válido.")
		@Size(max = 254, message = "El correo es muy largo.") String newEmail,
		@NotNull(message = "Escribe tu contraseña.")
		@Size(max = 128, message = "La contraseña tiene máximo 128 caracteres.") String password) {

	@Override
	public String toString() {
		return "ChangeEmailRequest[]";
	}

}
