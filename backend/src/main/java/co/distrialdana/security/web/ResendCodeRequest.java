package co.distrialdana.security.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Cuerpo de POST /auth/codes/resend. */
record ResendCodeRequest(
		@NotBlank(message = "Escribe tu correo.") @Email(message = "El correo no es válido.") String email,
		@NotNull(message = "Indica para qué es el código.")
		@Pattern(regexp = "account_activation|password_reset", message = "Usa account_activation o password_reset.") String purpose) {

	@Override
	public String toString() {
		return "ResendCodeRequest[purpose=" + purpose + "]";
	}

}
