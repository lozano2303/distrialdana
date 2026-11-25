package co.distrialdana.security.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Cuerpo de POST /auth/login. No se valida el largo mínimo de la contraseña: eso da pistas a un atacante. */
record LoginRequest(@NotBlank(message = "Escribe tu correo.") @Size(max = 254) String email,
		@NotBlank(message = "Escribe tu contraseña.") @Size(max = 128) String password) {

	@Override
	public String toString() {
		return "LoginRequest[]";
	}

}
