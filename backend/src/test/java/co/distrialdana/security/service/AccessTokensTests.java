package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

class AccessTokensTests {

	private static final String SECRET = "llave-de-prueba-que-mide-mas-de-32-caracteres";

	private final AccessTokens tokens = new AccessTokens(SECRET);

	@Test
	void withoutA256BitKeyTheApiDoesNotStart() {
		assertThatThrownBy(() -> new AccessTokens("corta")).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("256 bits");
		assertThatThrownBy(() -> new AccessTokens("")).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void aTokenCarriesSubJtiAndRoles() {
		UUID user = UUID.randomUUID();
		UUID session = UUID.randomUUID();

		Jwt jwt = tokens.decode(tokens.issue(user, session, List.of("admin", "treasury"), Instant.now()));

		assertThat(jwt.getSubject()).isEqualTo(user.toString());
		assertThat(jwt.getId()).isEqualTo(session.toString());
		assertThat(jwt.getClaimAsStringList(AccessTokens.ROLES_CLAIM)).containsExactly("admin", "treasury");
		assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
	}

	@Test
	void aTokenSignedWithAnotherKeyIsRejected() {
		String foreign = new AccessTokens("otra-llave-distinta-que-tambien-es-larga")
			.issue(UUID.randomUUID(), UUID.randomUUID(), List.of("admin"), Instant.now());

		assertThatThrownBy(() -> tokens.decode(foreign)).isInstanceOf(JwtException.class);
	}

	@Test
	void anExpiredTokenIsRejected() {
		String old = tokens.issue(UUID.randomUUID(), UUID.randomUUID(), List.of(),
				Instant.now().minus(Duration.ofMinutes(20)));

		assertThatThrownBy(() -> tokens.decode(old)).isInstanceOf(JwtException.class);
	}

}
