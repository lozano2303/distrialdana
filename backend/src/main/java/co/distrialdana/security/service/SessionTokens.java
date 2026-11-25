package co.distrialdana.security.service;

import java.time.Instant;

/**
 * Lo que recibe quien inicia o renueva la sesión. El token de renovación va en una cookie (web) o en el cuerpo
 * (app de campo); de eso se encarga la capa web.
 */
public record SessionTokens(String accessToken, long expiresInSeconds, String refreshToken,
		Instant refreshTokenExpiresAt) {

	@Override
	public String toString() {
		// Nunca los tokens en los registros
		return "SessionTokens[expiresInSeconds=" + expiresInSeconds + "]";
	}

}
