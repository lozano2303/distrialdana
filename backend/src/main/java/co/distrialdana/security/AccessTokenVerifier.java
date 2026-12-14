package co.distrialdana.security;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;

import co.distrialdana.security.service.AccessTokens;
import co.distrialdana.security.service.OpenSessions;

/**
 * Valida un token de acceso para quien no pasa por los filtros HTTP de Spring Security: el {@code CONNECT} de STOMP del
 * proceso de tiempo real (07-api/realtime.md). Revisa lo mismo que la API: firma, algoritmo, vencimiento y que la sesión
 * siga abierta.
 */
@Service
public class AccessTokenVerifier {

	private final AccessTokens tokens;

	private final OpenSessions openSessions;

	AccessTokenVerifier(AccessTokens tokens, OpenSessions openSessions) {
		this.tokens = tokens;
		this.openSessions = openSessions;
	}

	/** A quién pertenece un token válido, con qué roles y hasta cuándo sirve. */
	public record VerifiedToken(UUID userId, UUID sessionId, Set<String> roles, Instant expiresAt) {

		public VerifiedToken {
			roles = Set.copyOf(roles);
		}

	}

	/** Vacío si el token no es válido, ya venció o su sesión se cerró. */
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
			UUID sessionId = UUID.fromString(id);
			if (!openSessions.isOpen(sessionId)) {
				return Optional.empty();
			}
			List<String> roles = jwt.getClaimAsStringList(AccessTokens.ROLES_CLAIM);
			return Optional.of(new VerifiedToken(UUID.fromString(subject), sessionId,
					roles == null ? Set.of() : Set.copyOf(roles), expiresAt));
		}
		catch (JwtException | IllegalArgumentException ex) {
			return Optional.empty();
		}
	}

	/** Olvida lo que sabía de una sesión que se acaba de cerrar en otro proceso. */
	public void sessionClosed(UUID sessionId) {
		openSessions.forget(sessionId);
	}

}
