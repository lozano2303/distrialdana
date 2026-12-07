package co.distrialdana.security.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Cuerpo de POST /auth/reauthenticate: la contraseña y para qué se confirma. */
record ReauthenticateRequest(
		@NotNull(message = "Escribe tu contraseña.")
		@Size(max = 128, message = "La contraseña tiene máximo 128 caracteres.") String password,
		@NotNull(message = "Falta el propósito.")
		@Pattern(regexp = "^(sessions|signing)$", message = "El propósito es sessions o signing.") String purpose) {

	@Override
	public String toString() {
		return "ReauthenticateRequest[purpose=" + purpose + "]";
	}

}
