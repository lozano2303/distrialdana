package co.distrialdana.security.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** Cuerpo de POST /auth/password-reset. */
record PasswordResetRequest(@NotBlank(message = "Escribe tu correo.") @Email(message = "El correo no es válido.") String email) {

	@Override
	public String toString() {
		return "PasswordResetRequest[]";
	}

}
