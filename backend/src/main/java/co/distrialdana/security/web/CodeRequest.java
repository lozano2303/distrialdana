package co.distrialdana.security.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Cuerpo de POST /me/email/confirm: solo el código, porque la cuenta sale del token. */
record CodeRequest(
		@NotNull(message = "Escribe el código.") @Pattern(regexp = "^[0-9]{6}$", message = "El código tiene 6 dígitos.") String code) {

	@Override
	public String toString() {
		return "CodeRequest[]";
	}

}
