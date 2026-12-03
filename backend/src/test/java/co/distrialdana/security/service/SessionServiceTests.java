package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.AccountLocked;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AccountLockout;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LoginCredentials;
import co.distrialdana.security.persistence.LoginCredentialsRepository;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.UserRole;
import co.distrialdana.security.persistence.UserRoleRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@RecordApplicationEvents
class SessionServiceTests {

	private static final String PASSWORD = "una frase larga de prueba";

	@Autowired
	private SessionService sessions;

	@Autowired
	private AccessTokens accessTokens;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private RoleRepository roles;

	@Autowired
	private UserRoleRepository userRoles;

	@Autowired
	private LoginCredentialsRepository credentials;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private MutableClock clock;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private ApplicationEvents events;

	@MockitoBean
	private AccountEmailSender emails;

	private String email;

	private RequestOrigin origin;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		email = "sesion-" + UUID.randomUUID() + "@example.com";
		// Una red distinta en cada prueba, para que el límite por IP no se cruce entre pruebas
		origin = new RequestOrigin(SecurityTestSupport.randomIpv6(), "Prueba");
	}

	/** Otra dirección del mismo /64 que la de la prueba: la misma conexión, para los límites (S-09). */
	private RequestOrigin sameNetwork(int host) {
		byte[] address = origin.ipAddress().getAddress();
		address[14] = (byte) (host >> 8);
		address[15] = (byte) host;
		try {
			return new RequestOrigin(InetAddress.getByAddress(address), "Prueba");
		}
		catch (java.net.UnknownHostException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * Hallazgo S-09: el límite de 20 intentos cuenta todo el /64. Antes, cambiar la dirección dentro de la misma red
	 * daba 20 intentos nuevos cada vez.
	 */
	@Test
	void theIpLimitCountsTheWholeIpv6Network() {
		createUser("active");
		for (int i = 0; i < SessionService.MAX_ATTEMPTS_PER_IP; i++) {
			RequestOrigin from = sameNetwork(i + 1);
			String other = "otra-" + i + "-" + email;
			assertThat(failure(() -> sessions.login(other, "mala", from)).getCode()).isEqualTo("invalid_credentials");
		}

		ApiException limited = failure(() -> sessions.login(email, PASSWORD, sameNetwork(999)));
		assertThat(limited.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
		assertThat(limited.getCode()).isEqualTo("too_many_attempts");

		// Otra red sí puede
		assertThat(sessions.login(email, PASSWORD, new RequestOrigin(SecurityTestSupport.randomIpv6(), "Prueba"))
			.accessToken()).isNotBlank();
	}

	private UUID createUser(String status) {
		return tx.execute(tx -> {
			AppUser user = users.save(new AppUser(statuses.findByCode(status).orElseThrow(), UserType.CUSTOMER, email));
			credentials.save(new LoginCredentials(user, passwordEncoder.encode(PASSWORD)));
			userRoles.save(new UserRole(user, roles.findByCode("customer").orElseThrow(), null));
			return user.getId();
		});
	}

	private ApiException failure(Runnable action) {
		try {
			action.run();
		}
		catch (ApiException ex) {
			return ex;
		}
		throw new AssertionError("Se esperaba un error");
	}

	private String lastFailureReason() {
		return jdbc.queryForObject(
				"select failure_reason::text from security.login_attempt where ip_address = ?::inet order by login_attempt_id desc limit 1",
				String.class, origin.ipAddress().getHostAddress());
	}

	@Test
	void loginGivesAJwtWithoutPersonalDataAndARefreshToken() {
		UUID userId = createUser("active");

		SessionTokens tokens = sessions.login(email, PASSWORD, origin);

		Jwt jwt = accessTokens.decode(tokens.accessToken());
		assertThat(jwt.getSubject()).isEqualTo(userId.toString());
		assertThat(jwt.getClaimAsStringList(AccessTokens.ROLES_CLAIM)).containsExactly("customer");
		assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(15));
		assertThat(jwt.getClaims()).doesNotContainKeys("email", "name");
		assertThat(tokens.expiresInSeconds()).isEqualTo(900);
		assertThat(jdbc.queryForObject("select count(*) from security.auth_session where jti = ?::uuid", Long.class,
				jwt.getId())).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from security.refresh_token where token_hash = ?", Long.class,
				tokens.refreshToken())).as("el token nunca se guarda tal cual").isZero();
		assertThat(jdbc.queryForObject("select count(*) from security.refresh_token where token_hash = ?", Long.class,
				SessionService.hash(tokens.refreshToken()))).isEqualTo(1);
		assertThat(jdbc.queryForObject("select last_login_at is not null from security.app_user where app_user_id = ?",
				Boolean.class, userId)).isTrue();
	}

	@Test
	void aWrongPasswordAndAnUnknownEmailLookTheSame() {
		createUser("active");

		ApiException wrong = failure(() -> sessions.login(email, "otra frase cualquiera", origin));
		assertThat(lastFailureReason()).isEqualTo("bad_password");
		ApiException unknown = failure(() -> sessions.login("nadie-" + email, PASSWORD, origin));
		assertThat(lastFailureReason()).isEqualTo("unknown_email");

		assertThat(wrong.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
		assertThat(wrong.getCode()).isEqualTo(unknown.getCode()).isEqualTo("invalid_credentials");
		assertThat(wrong.getMessage()).isEqualTo(unknown.getMessage());
	}

	@Test
	void fiveFailuresLockTheAccountForFifteenMinutes() {
		UUID userId = createUser("active");
		for (int i = 0; i < 5; i++) {
			assertThat(failure(() -> sessions.login(email, "mala " + UUID.randomUUID(), origin)).getCode())
				.isEqualTo("invalid_credentials");
		}

		ApiException locked = failure(() -> sessions.login(email, PASSWORD, origin));
		assertThat(locked.getStatus()).isEqualTo(HttpStatus.LOCKED);
		assertThat(locked.getCode()).isEqualTo("account_locked");
		assertThat(locked.getRetryAfter()).hasValueSatisfying(
				wait -> assertThat(wait).isBetween(Duration.ofMinutes(14), Duration.ofMinutes(15)));
		assertThat(lastFailureReason()).isEqualTo("account_locked");
		assertThat(events.stream(AccountLocked.class).map(AccountLocked::userId).toList()).containsExactly(userId);

		clock.advance(Duration.ofMinutes(15));
		assertThat(sessions.login(email, PASSWORD, origin).accessToken()).isNotBlank();
	}

	/**
	 * Muchas contraseñas a la vez (hallazgo S-04): solo 5 se revisan antes del bloqueo. Sin bloquear la fila, cada
	 * intento leía el mismo contador y una ráfaga probaba tantas contraseñas como mandara.
	 */
	@Test
	void aBurstOfWrongPasswordsChecksOnlyFiveBeforeTheLock() throws Exception {
		createUser("active");
		burstOfWrongPasswords();
	}

	/** Igual, cuando la cuenta ya tenía un fallo: el contador existe y la ráfaga no debe pisarlo. */
	@Test
	void aBurstAfterAFailureStillChecksOnlyFiveInTotal() throws Exception {
		createUser("active");
		failure(() -> sessions.login(email, "mala", origin));
		burstOfWrongPasswords();
	}

	private void burstOfWrongPasswords() throws Exception {
		int burst = 12;
		ExecutorService pool = Executors.newFixedThreadPool(burst);
		try {
			CyclicBarrier start = new CyclicBarrier(burst);
			Callable<String> attempt = () -> {
				start.await();
				try {
					sessions.login(email, "mala " + UUID.randomUUID(), origin);
					return "entró";
				}
				catch (ApiException ex) {
					return ex.getCode();
				}
			};
			List<Future<String>> results = pool.invokeAll(java.util.Collections.nCopies(burst, attempt));
			List<String> codes = new java.util.ArrayList<>();
			for (Future<String> result : results) {
				codes.add(result.get());
			}

			assertThat(codes).as("respuestas de la ráfaga").containsOnly("invalid_credentials", "account_locked");
			assertThat(jdbc.queryForObject(
					"select count(*) from security.login_attempt where email_attempted = ? and failure_reason = 'bad_password'",
					Long.class, email)).as("contraseñas revisadas").isEqualTo(AccountLockout.MAX_FAILURES);
			assertThat(failure(() -> sessions.login(email, PASSWORD, origin)).getCode()).isEqualTo("account_locked");
		}
		finally {
			pool.shutdownNow();
		}
	}

	@Test
	void failuresOutsideTheWindowDoNotAddUp() {
		createUser("active");
		for (int i = 0; i < 4; i++) {
			failure(() -> sessions.login(email, "mala", origin));
		}
		clock.advance(Duration.ofMinutes(15));
		failure(() -> sessions.login(email, "mala", origin));

		assertThat(sessions.login(email, PASSWORD, origin).accessToken()).isNotBlank();
	}

	@Test
	void anAccountWithoutActivationOrInactiveCannotEnter() {
		createUser("pending_activation");
		assertThat(failure(() -> sessions.login(email, "mala", origin)).getCode()).isEqualTo("invalid_credentials");
		ApiException pending = failure(() -> sessions.login(email, PASSWORD, origin));
		assertThat(pending.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
		assertThat(pending.getCode()).isEqualTo("email_not_verified");
		assertThat(lastFailureReason()).isEqualTo("email_not_verified");

		email = "suspendida-" + email;
		createUser("suspended");
		assertThat(failure(() -> sessions.login(email, PASSWORD, origin)).getCode()).isEqualTo("account_inactive");
		assertThat(lastFailureReason()).isEqualTo("account_inactive");
	}

	@Test
	void anIpGetsTwentyAttemptsEveryFifteenMinutes() {
		for (int i = 0; i < SessionService.MAX_ATTEMPTS_PER_IP; i++) {
			assertThat(failure(() -> sessions.login("nadie-" + UUID.randomUUID() + "@example.com", PASSWORD, origin))
				.getCode()).isEqualTo("invalid_credentials");
		}

		ApiException limited = failure(() -> sessions.login(email, PASSWORD, origin));

		assertThat(limited.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
		assertThat(limited.getCode()).isEqualTo("too_many_attempts");
		assertThat(limited.getRetryAfter()).isPresent();
		assertThat(lastFailureReason()).isEqualTo("ip_limit_reached");
	}

	/**
	 * Dos renovaciones a la vez con el mismo token (hallazgo S-03): solo una gana. Sin bloquear la fila, las dos lo
	 * veían sin usar y la sesión quedaba con dos tokens vivos. Se repite varias veces porque es una carrera.
	 */
	@Test
	void twoRefreshesAtTheSameTimeNeverSplitTheSession() throws Exception {
		createUser("active");
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			for (int round = 0; round < 8; round++) {
				SessionTokens tokens = sessions.login(email, PASSWORD, origin);
				String jti = accessTokens.decode(tokens.accessToken()).getId();
				CyclicBarrier start = new CyclicBarrier(2);
				Callable<Boolean> refresh = () -> {
					start.await();
					try {
						sessions.refresh(tokens.refreshToken());
						return true;
					}
					catch (ApiException ex) {
						return false;
					}
				};
				List<Future<Boolean>> results = pool.invokeAll(List.of(refresh, refresh));

				long wins = 0;
				for (Future<Boolean> result : results) {
					wins += result.get() ? 1 : 0;
				}
				assertThat(wins).as("renovaciones que ganaron en la vuelta %d", round).isLessThanOrEqualTo(1);
				assertThat(jdbc.queryForObject("""
						select count(*) from security.refresh_token t
						join security.auth_session s on s.auth_session_id = t.auth_session_id
						where s.jti = ?::uuid and t.revoked_at is null
						""", Long.class, jti)).as("tokens vivos en la vuelta %d", round).isLessThanOrEqualTo(1);
			}
		}
		finally {
			pool.shutdownNow();
		}
	}

	@Test
	void theRefreshTokenRotatesAndReusingAnOldOneEndsTheSession() {
		createUser("active");
		SessionTokens first = sessions.login(email, PASSWORD, origin);

		SessionTokens second = sessions.refresh(first.refreshToken());
		assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
		String jti = accessTokens.decode(second.accessToken()).getId();
		assertThat(jti).isEqualTo(accessTokens.decode(first.accessToken()).getId());

		// Alguien usa el token viejo: se cierra la sesión completa, también para el token nuevo
		assertThat(failure(() -> sessions.refresh(first.refreshToken())).getCode()).isEqualTo("invalid_refresh_token");
		assertThat(jdbc.queryForObject("select revoke_reason::text from security.auth_session where jti = ?::uuid",
				String.class, jti)).isEqualTo("refresh_token_reuse");
		assertThat(failure(() -> sessions.refresh(second.refreshToken())).getCode()).isEqualTo("invalid_refresh_token");
	}

	@Test
	void anExpiredOrUnknownRefreshTokenDoesNotWork() {
		createUser("active");
		SessionTokens tokens = sessions.login(email, PASSWORD, origin);
		assertThat(failure(() -> sessions.refresh("no-existe")).getCode()).isEqualTo("invalid_refresh_token");

		clock.advance(Duration.ofDays(7));

		assertThat(failure(() -> sessions.refresh(tokens.refreshToken())).getCode()).isEqualTo("invalid_refresh_token");
	}

	@Test
	void loggingOutEndsTheSession() {
		createUser("active");
		SessionTokens tokens = sessions.login(email, PASSWORD, origin);
		UUID jti = UUID.fromString(accessTokens.decode(tokens.accessToken()).getId());

		sessions.logout(jti);
		sessions.logout(jti);

		assertThat(jdbc.queryForObject("select revoke_reason::text from security.auth_session where jti = ?", String.class,
				jti)).isEqualTo("logout");
		assertThat(failure(() -> sessions.refresh(tokens.refreshToken())).getCode()).isEqualTo("invalid_refresh_token");
		List<Boolean> open = jdbc.queryForList(
				"select t.revoked_at is null from security.refresh_token t join security.auth_session s using (auth_session_id) where s.jti = ?",
				Boolean.class, jti);
		assertThat(open).containsOnly(false);
	}

	@Test
	void aSuspendedAccountCannotRefresh() {
		UUID userId = createUser("active");
		SessionTokens tokens = sessions.login(email, PASSWORD, origin);
		jdbc.update(
				"update security.app_user set user_status_id = (select user_status_id from security.user_status where code = 'suspended') where app_user_id = ?",
				userId);

		assertThat(failure(() -> sessions.refresh(tokens.refreshToken())).getCode()).isEqualTo("invalid_refresh_token");
	}

}
