package co.distrialdana.security.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

import co.distrialdana.platform.ApiException;

/** Lee sub y jti del token de acceso. Si faltan, el token no sirve: 401. */
final class TokenClaims {

	private TokenClaims() {
	}

	static UUID userId(Jwt jwt) {
		return uuid(jwt.getSubject());
	}

	static UUID sessionId(Jwt jwt) {
		return uuid(jwt.getId());
	}

	private static UUID uuid(String value) {
		if (value == null) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"El token de acceso no es válido.");
		}
		return UUID.fromString(value);
	}

}
