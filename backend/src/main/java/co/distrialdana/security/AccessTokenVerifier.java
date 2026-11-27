package co.distrialdana.security;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;

import co.distrialdana.security.service.AccessTokens;

/**
 * Valida un token de acceso para quien no pasa por los filtros HTTP de Spring Security: el {@code CONNECT} de STOMP del
 * proceso de tiempo real (07-api/realtime.md). Revisa lo mismo que la API: firma, algoritmo y vencimiento.
 */
@Service
public class AccessTokenVerifier {

	private final AccessTokens tokens;

	AccessTokenVerifier(AccessTokens tokens) {
		this.tokens = tokens;
	}

	/** A quién pertenece un token válido y hasta cuándo sirve. */
	public record VerifiedToken(UUID userId, UUID sessionId, Instant expiresAt) {
	}

	/** Vacío si el token no es válido o ya venció. */
	public Optional<VerifiedToken> verify(String token) {
		if (token == null || token.isBlank()) {
			return Optional.empty();
		}
		try {
			Jwt jwt = tokens.decode(token);
			String subject = jwt.getSubject();
			String id = jwt.getId();
			Instant expiresAt = jwt.getExpiresAt();
			if (subject == null || id == null || expiresAt == null) {
				return Optional.empty();
			}
			return Optional.of(new VerifiedToken(UUID.fromString(subject), UUID.fromString(id), expiresAt));
		}
		catch (JwtException | IllegalArgumentException ex) {
			return Optional.empty();
		}
	}

}
