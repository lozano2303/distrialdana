package co.distrialdana.merchandising.api;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

import co.distrialdana.platform.ApiException;

/** La cuenta de quien hace la petición. */
final class CurrentUser {

	private CurrentUser() {
	}

	static UUID id(Jwt jwt) {
		String subject = jwt.getSubject();
		if (subject == null) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"El token de acceso no es válido.");
		}
		return UUID.fromString(subject);
	}

}
