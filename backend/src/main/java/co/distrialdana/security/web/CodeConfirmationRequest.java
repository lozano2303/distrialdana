package co.distrialdana.security.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Cuerpo de POST /auth/activate (CodeConfirmation en el contrato). */
record CodeConfirmationRequest(
		@NotBlank(message = "Escribe tu correo.") @Email(message = "El correo no es válido.") String email,
		@NotNull(message = "Escribe el código.") @Pattern(regexp = "^[0-9]{6}$", message = "El código tiene 6 dígitos.") String code) {

	@Override
	public String toString() {
		return "CodeConfirmationRequest[]";
	}

}
