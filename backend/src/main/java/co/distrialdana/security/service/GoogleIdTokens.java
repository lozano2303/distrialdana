package co.distrialdana.security.service;

import java.time.Clock;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

import co.distrialdana.platform.ApiException;

/**
 * Valida el token de identidad que Google le entrega a la web o a la app (ADR-006): firma con las llaves públicas de
 * Google, emisor, audiencia (uno de nuestros client ID), vencimiento y correo verificado.
 */
@Component
public class GoogleIdTokens {

	static final String JWK_SET_URI = "https://www.googleapis.com/oauth2/v3/certs";

	private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");

	private final List<String> clientIds;

	private final NimbusJwtDecoder decoder;

	@Autowired
	GoogleIdTokens(@Value("${distrialdana.security.google.client-id:}") List<String> clientIds, Clock clock) {
		this(clientIds, NimbusJwtDecoder.withJwkSetUri(JWK_SET_URI).build(), clock);
	}

	/** Para las pruebas: un decodificador con una llave propia en vez de las de Google. */
	GoogleIdTokens(List<String> clientIds, NimbusJwtDecoder decoder, Clock clock) {
		this.clientIds = clientIds.stream().map(String::strip).filter(id -> !id.isEmpty()).toList();
		JwtTimestampValidator timestamps = new JwtTimestampValidator();
		timestamps.setClock(clock);
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps,
				new JwtClaimValidator<Object>(JwtClaimNames.ISS, iss -> ISSUERS.contains(String.valueOf(iss))),
				new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
						aud -> aud != null && aud.stream().anyMatch(this.clientIds::contains)),
				new JwtClaimValidator<Object>("email_verified", verified -> "true".equals(String.valueOf(verified)))));
		this.decoder = decoder;
	}

	/** El token validado, o 401 invalid_google_token. Si Google no responde o no hay client ID, 503. */
	public GoogleIdentity verify(String idToken) {
		if (clientIds.isEmpty()) {
			throw unavailable("El inicio de sesión con Google no está configurado.");
		}
		Jwt jwt;
		try {
			jwt = decoder.decode(idToken);
		}
		catch (BadJwtException ex) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_google_token", "Google no confirmó tu cuenta",
					"Vuelve a elegir tu cuenta de Google.");
		}
		catch (JwtException ex) {
			throw unavailable("No pudimos comunicarnos con Google. Intenta de nuevo en unos minutos.");
		}
		String email = jwt.getClaimAsString("email");
		if (email == null || email.isBlank() || jwt.getSubject() == null) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_google_token", "Google no confirmó tu cuenta",
					"Tu cuenta de Google no compartió el correo.");
		}
		return new GoogleIdentity(jwt.getSubject(), email, jwt.getClaimAsString("given_name"),
				jwt.getClaimAsString("family_name"));
	}

	private static ApiException unavailable(String detail) {
		return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "google_login_unavailable",
				"No se puede entrar con Google ahora", detail);
	}

}
