package co.distrialdana.security;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.JdbcTemplate;

import co.distrialdana.security.persistence.AuthSession;
import co.distrialdana.security.service.AccessTokens;

/**
 * Tokens de acceso para las pruebas de otros módulos, con una sesión abierta de verdad detrás: la API rechaza el token
 * de una sesión que no existe o ya se cerró (ADR-006). Si la persona no existe todavía, la crea con ese id.
 */
@TestComponent
public class TestSessions {

	private final JdbcTemplate jdbc;

	private final AccessTokens tokens;

	TestSessions(JdbcTemplate jdbc, AccessTokens tokens) {
		this.jdbc = jdbc;
		this.tokens = tokens;
	}

	public String issue(UUID userId, List<String> roles, Instant now) {
		jdbc.update("""
				insert into security.app_user (app_user_id, user_status_id, user_type, email)
				select ?, user_status_id, 'internal'::security.user_type_enum, ? from security.user_status where code = 'active'
				on conflict (app_user_id) do nothing
				""", userId, "sesion-" + UUID.randomUUID() + "@example.com");
		UUID jti = UUID.randomUUID();
		jdbc.update("""
				insert into security.auth_session (app_user_id, jti, created_at, expires_at) values (?, ?, ?, ?)
				""", userId, jti, Timestamp.from(now), Timestamp.from(now.plus(AuthSession.MAX_DURATION)));
		return tokens.issue(userId, jti, roles, now);
	}

}
