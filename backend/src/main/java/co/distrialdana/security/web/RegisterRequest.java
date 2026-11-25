package co.distrialdana.security.web;

import java.util.Set;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de POST /auth/register (07-api/contracts/01-security.yaml, RegisterRequest).
 * La contraseña va de 12 a 128 caracteres, sin exigir mayúsculas ni símbolos (NIST SP 800-63B).
 */
record RegisterRequest(
		@NotBlank(message = "Escribe tu correo.") @Email(message = "El correo no es válido.")
		@Size(max = 254, message = "El correo es muy largo.") String email,
		@NotNull(message = "Escribe una contraseña.")
		@Size(min = 12, max = 128, message = "La contraseña debe tener entre 12 y 128 caracteres.") String password,
		@NotBlank(message = "Escribe tu nombre.") @Size(max = 80, message = "Máximo 80 caracteres.") String firstName,
		@NotBlank(message = "Escribe tu apellido.") @Size(max = 80, message = "Máximo 80 caracteres.") String lastName,
		@NotEmpty(message = "Acepta la política de datos y los términos.") Set<@NotNull Long> acceptedDocumentIds) {

	RegisterRequest {
		acceptedDocumentIds = acceptedDocumentIds == null ? null : Set.copyOf(acceptedDocumentIds);
	}

	@Override
	public String toString() {
		return "RegisterRequest[acceptedDocumentIds=" + acceptedDocumentIds + "]";
	}

}
