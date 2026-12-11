package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LoginCredentials;
import co.distrialdana.security.persistence.LoginCredentialsRepository;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;
import co.distrialdana.security.persistence.UserRole;
import co.distrialdana.security.persistence.UserRoleRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class PasswordResetServiceTests {

	private static final String PASSWORD = "la contraseña de siempre";

	@Autowired
	private PasswordResetService reset;

	@Autowired
	private SessionService sessions;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private UserProfileRepository profiles;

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

	@MockitoBean
	private AccountEmailSender emails;

	private String email;

	private RequestOrigin origin;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		email = "recuperar-" + UUID.randomUUID() + "@example.com";
		origin = new RequestOrigin(SecurityTestSupport.randomIpv6(), "Prueba");
	}

	private UUID createUser(String status, boolean withPassword) {
		return tx.execute(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode(status).orElseThrow(), UserType.CUSTOMER, email));
			profiles.save(new UserProfile(user, "Laura", "Pérez"));
			if (withPassword) {
				credentials.save(new LoginCredentials(user, passwordEncoder.encode(PASSWORD)));
			}
			userRoles.save(new UserRole(user, roles.findByCode("customer").orElseThrow(), null));
			return user.getId();
		});
	}

	/** Pide el código y devuelve el que habría llegado por correo (el último enviado). */
	private String requestCode() {
		reset.requestReset(email, origin);
		ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
		verify(emails, org.mockito.Mockito.atLeastOnce()).sendPasswordResetCode(eq(email), eq("Laura"), code.capture());
		List<String> all = code.getAllValues();
		return all.get(all.size() - 1);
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

	private String hashOf(UUID userId) {
		return jdbc.queryForObject("select password_hash from security.login_credentials where app_user_id = ?",
				String.class, userId);
	}

	@Test
	void theCodeChangesThePasswordAndClosesEverySession() {
		UUID userId = createUser("active", true);
		sessions.login(email, PASSWORD, origin);
		sessions.login(email, PASSWORD, origin);

		reset.confirmReset(email, requestCode(), "una contraseña totalmente nueva");

		assertThat(passwordEncoder.matches("una contraseña totalmente nueva", hashOf(userId))).isTrue();
		assertThat(jdbc.queryForList(
				"select revoke_reason::text from security.auth_session where app_user_id = ?", String.class, userId))
			.hasSize(2)
			.containsOnly("password_change");
		assertThat(failure(() -> sessions.login(email, PASSWORD, origin)).getCode()).isEqualTo("invalid_credentials");
		assertThat(sessions.login(email, "una contraseña totalmente nueva", origin).accessToken()).isNotBlank();
	}

	@Test
	void unknownOrInactiveAccountsGetNoCode() {
		reset.requestReset(email, origin);
		createUser("pending_activation", true);
		reset.requestReset(email, origin);

		verify(emails, never()).sendPasswordResetCode(anyString(), anyString(), anyString());
		assertThat(failure(() -> reset.confirmReset(email, "123456", "una contraseña totalmente nueva")).getCode())
			.isEqualTo("invalid_code");
	}

	@Test
	void noneOfTheLastFivePasswordsCanBeReused() {
		UUID userId = createUser("active", true);
		List<String> passwords = List.of("segunda contraseña larga", "tercera contraseña larga",
				"cuarta contraseña larga", "quinta contraseña larga");
		for (String next : passwords) {
			reset.confirmReset(email, requestCode(), next);
		}

		// La actual y las 4 anteriores (la primera incluida) no se pueden repetir
		for (String used : List.of(PASSWORD, "segunda contraseña larga", "quinta contraseña larga")) {
			String code = requestCode();
			ApiException reused = failure(() -> reset.confirmReset(email, code, used));
			assertThat(reused.getCode()).isEqualTo("password_recently_used");
			// El código no se gastó: sirve con otra contraseña
			if (used.equals(PASSWORD)) {
				reset.confirmReset(email, code, "sexta contraseña larga");
			}
		}

		// Ya hay 5 más nuevas que la primera: la primera vuelve a servir
		reset.confirmReset(email, requestCode(), PASSWORD);
		assertThat(passwordEncoder.matches(PASSWORD, hashOf(userId))).isTrue();
		assertThat(jdbc.queryForObject("select count(*) from security.password_history where app_user_id = ?", Long.class,
				userId)).isEqualTo(PasswordChanges.PREVIOUS_PASSWORDS);
	}

	@Test
	void aWrongOrExpiredCodeDoesNotChangeAnything() {
		UUID userId = createUser("active", true);
		String before = hashOf(userId);
		String code = requestCode();
		String wrong = code.equals("000000") ? "111111" : "000000";

		assertThat(failure(() -> reset.confirmReset(email, wrong, "una contraseña totalmente nueva")).getCode())
			.isEqualTo("invalid_code");
		assertThat(jdbc.queryForObject(
				"select attempts from security.verification_code where app_user_id = ? and purpose = 'password_reset'",
				Short.class, userId)).isEqualTo((short) 1);

		clock.advance(Duration.ofMinutes(15));
		assertThat(failure(() -> reset.confirmReset(email, code, "una contraseña totalmente nueva")).getCode())
			.isEqualTo("invalid_code");
		assertThat(hashOf(userId)).isEqualTo(before);
	}

	@Test
	void anAccountThatOnlyUsedGoogleGetsAPassword() {
		UUID userId = createUser("active", false);

		reset.confirmReset(email, requestCode(), "ahora tambien con contraseña");

		assertThat(passwordEncoder.matches("ahora tambien con contraseña", hashOf(userId))).isTrue();
	}

	@Test
	void resettingUnlocksTheAccount() {
		createUser("active", true);
		for (int i = 0; i < 5; i++) {
			failure(() -> sessions.login(email, "mala", origin));
		}
		assertThat(failure(() -> sessions.login(email, PASSWORD, origin)).getCode()).isEqualTo("account_locked");

		reset.confirmReset(email, requestCode(), "una contraseña totalmente nueva");

		assertThat(sessions.login(email, "una contraseña totalmente nueva", origin).accessToken()).isNotBlank();
		verify(emails, times(1)).sendPasswordResetCode(eq(email), eq("Laura"), anyString());
	}

	/** Hallazgo S-03: sin un código correcto nadie averigua cuál es la contraseña de una cuenta. */
	@Test
	void aWrongCodeNeverRevealsThatThePasswordIsTheCurrentOne() {
		UUID userId = createUser("active", true);
		requestCode();

		ApiException wrong = failure(() -> reset.confirmReset(email, "no-es", PASSWORD));

		assertThat(wrong.getCode()).isEqualTo("invalid_code");
		// Y el intento cuenta para el tope de 5
		assertThat(jdbc.queryForObject("select attempts from security.verification_code where app_user_id = ?",
				Integer.class, userId))
			.isEqualTo(1);
	}

}
