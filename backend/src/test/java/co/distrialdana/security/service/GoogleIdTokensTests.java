package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import co.distrialdana.platform.ApiException;

/** Tokens firmados con una llave de prueba en lugar de las de Google: así no se llama a Google. */
class GoogleIdTokensTests {

	private static final String CLIENT_ID = "web-de-prueba.apps.googleusercontent.com";

	private static final Instant NOW = Instant.parse("2026-11-26T15:00:00Z");

	private static KeyPair keys;

	private static KeyPair otherKeys;

	@BeforeAll
	static void generateKeys() throws NoSuchAlgorithmException {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		keys = generator.generateKeyPair();
		otherKeys = generator.generateKeyPair();
	}

	private static GoogleIdTokens verifier(List<String> clientIds) {
		return new GoogleIdTokens(clientIds,
				NimbusJwtDecoder.withPublicKey((RSAPublicKey) keys.getPublic()).build(),
				Clock.fixed(NOW, ZoneOffset.UTC));
	}

	private static String token(KeyPair signer, Map<String, Object> overrides) {
		JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder().issuer("https://accounts.google.com")
			.audience(CLIENT_ID)
			.subject("108000000000000000001")
			.issueTime(Date.from(NOW.minus(Duration.ofMinutes(1))))
			.expirationTime(Date.from(NOW.plus(Duration.ofMinutes(59))))
			.claim("email", "laura@example.com")
			.claim("email_verified", true)
			.claim("given_name", "Laura")
			.claim("family_name", "Pérez");
		overrides.forEach(claims::claim);
		SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
		try {
			jwt.sign(new RSASSASigner((RSAPrivateKey) signer.getPrivate()));
		}
		catch (JOSEException ex) {
			throw new IllegalStateException(ex);
		}
		return jwt.serialize();
	}

	private static String code(Runnable action) {
		try {
			action.run();
		}
		catch (ApiException ex) {
			return ex.getCode();
		}
		throw new AssertionError("Se esperaba un error");
	}

	@Test
	void aValidTokenGivesTheIdentity() {
		GoogleIdentity identity = verifier(List.of("otro-cliente", " " + CLIENT_ID)).verify(token(keys, Map.of()));

		assertThat(identity).isEqualTo(new GoogleIdentity("108000000000000000001", "laura@example.com", "Laura", "Pérez"));
	}

	@Test
	void theIssuerWithoutHttpsAlsoWorks() {
		assertThat(verifier(List.of(CLIENT_ID)).verify(token(keys, Map.of("iss", "accounts.google.com"))).email())
			.isEqualTo("laura@example.com");
	}

	@Test
	void anyBrokenRuleIsAnInvalidToken() {
		GoogleIdTokens verifier = verifier(List.of(CLIENT_ID));

		assertThat(code(() -> verifier.verify(token(otherKeys, Map.of())))).isEqualTo("invalid_google_token");
		assertThat(code(() -> verifier.verify(token(keys, Map.of("aud", "otra-app"))))).isEqualTo("invalid_google_token");
		assertThat(code(() -> verifier.verify(token(keys, Map.of("iss", "https://otro.example.com")))))
			.isEqualTo("invalid_google_token");
		assertThat(code(() -> verifier.verify(token(keys, Map.of("email_verified", false)))))
			.isEqualTo("invalid_google_token");
		assertThat(code(() -> verifier
			.verify(token(keys, Map.of("exp", Date.from(NOW.minus(Duration.ofMinutes(5))))))))
			.isEqualTo("invalid_google_token");
		assertThat(code(() -> verifier.verify("esto no es un token"))).isEqualTo("invalid_google_token");
	}

	@Test
	void aTokenWithoutEmailIsInvalid() {
		String withoutEmail = token(keys, Map.of("email", ""));

		assertThat(code(() -> verifier(List.of(CLIENT_ID)).verify(withoutEmail))).isEqualTo("invalid_google_token");
	}

	@Test
	void withoutClientIdGoogleIsUnavailable() {
		assertThatThrownBy(() -> verifier(List.of(" ", "")).verify(token(keys, Map.of())))
			.isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("google_login_unavailable"));
	}

}
