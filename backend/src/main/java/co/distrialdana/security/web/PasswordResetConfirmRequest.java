package co.distrialdana.security.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Cuerpo de POST /auth/password-reset/confirm: el correo, el código y la contraseña nueva (12 a 128 caracteres). */
record PasswordResetConfirmRequest(
		@NotBlank(message = "Escribe tu correo.") @Email(message = "El correo no es válido.") String email,
		@NotNull(message = "Escribe el código.") @Pattern(regexp = "^[0-9]{6}$", message = "El código tiene 6 dígitos.") String code,
		@NotNull(message = "Escribe la contraseña nueva.")
		@Size(min = 12, max = 128, message = "La contraseña debe tener entre 12 y 128 caracteres.") String newPassword) {

	@Override
	public String toString() {
		return "PasswordResetConfirmRequest[]";
	}

}
