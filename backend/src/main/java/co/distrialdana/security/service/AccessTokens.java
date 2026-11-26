package co.distrialdana.security.service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

/**
 * Firma y valida el token de acceso: JWT HS256 de 15 minutos con sub, jti, roles, iat y exp, sin datos personales
 * (ADR-006, 07-api/authentication.md#qué-lleva-el-token-de-acceso). La misma aplicación firma y verifica.
 */
@Component
public final class AccessTokens {

	public static final Duration VALIDITY = Duration.ofMinutes(15);

	public static final String ROLES_CLAIM = "roles";

	private static final int MIN_KEY_BYTES = 32;

	private final JwtEncoder encoder;

	private final JwtDecoder decoder;

	AccessTokens(@Value("${distrialdana.security.jwt.secret}") String secret) {
		byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
		if (bytes.length < MIN_KEY_BYTES) {
			throw new IllegalStateException(
					"DISTRIALDANA_SECURITY_JWT_SECRET debe tener 256 bits o más (32 caracteres). La API no arranca sin ella.");
		}
		SecretKey key = new SecretKeySpec(bytes, "HmacSHA256");
		this.encoder = NimbusJwtEncoder.withSecretKey(key).build();
		this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
	}

	public String issue(UUID userId, UUID sessionId, List<String> roles, Instant now) {
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.subject(userId.toString())
			.id(sessionId.toString())
			.issuedAt(now)
			.expiresAt(now.plus(VALIDITY))
			.claim(ROLES_CLAIM, List.copyOf(roles))
			.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	/** Valida firma, algoritmo y vencimiento. Lo usa Spring Security con el Bearer de cada petición. */
	public Jwt decode(String token) {
		return decoder.decode(token);
	}

}
