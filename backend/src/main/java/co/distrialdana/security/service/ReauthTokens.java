package co.distrialdana.security.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

/**
 * El token de reautenticación (07-api/authentication.md#reautenticación): JWT de 2 minutos ligado a la persona, a la
 * sesión y a un propósito. Se firma con una llave derivada de la del token de acceso, así que nunca pasa por uno.
 */
@Component
final class ReauthTokens {

	static final Duration VALIDITY = Duration.ofMinutes(2);

	private static final String SESSION_CLAIM = "sid";

	private static final String PURPOSE_CLAIM = "purpose";

	private final NimbusJwtEncoder encoder;

	private final NimbusJwtDecoder decoder;

	ReauthTokens(@Value("${distrialdana.security.jwt.secret}") String secret, Clock clock) {
		SecretKey key = derive(secret);
		this.encoder = NimbusJwtEncoder.withSecretKey(key).build();
		this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
		JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
		timestamps.setClock(clock);
		this.decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps));
	}

	String issue(UUID userId, UUID sessionId, String purpose, Instant now) {
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.subject(userId.toString())
			.claim(SESSION_CLAIM, sessionId.toString())
			.claim(PURPOSE_CLAIM, purpose)
			.issuedAt(now)
			.expiresAt(now.plus(VALIDITY))
			.build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();
	}

	/** Si el token es de esta persona, esta sesión y este propósito, y no ha vencido. */
	boolean isValid(String token, UUID userId, UUID sessionId, String purpose) {
		if (token == null || token.isBlank()) {
			return false;
		}
		try {
			Jwt jwt = decoder.decode(token);
			return userId.toString().equals(jwt.getSubject())
					&& sessionId.toString().equals(jwt.getClaimAsString(SESSION_CLAIM))
					&& purpose.equals(jwt.getClaimAsString(PURPOSE_CLAIM));
		}
		catch (JwtException ex) {
			return false;
		}
	}

	private static SecretKey derive(String secret) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return new SecretKeySpec(mac.doFinal("reauthentication".getBytes(StandardCharsets.UTF_8)), "HmacSHA256");
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException("No se pudo derivar la llave de reautenticación", ex);
		}
	}

}
