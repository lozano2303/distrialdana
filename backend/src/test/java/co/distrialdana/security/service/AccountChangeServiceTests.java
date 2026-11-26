package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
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
class AccountChangeServiceTests {

	private static final String PASSWORD = "la contraseña de siempre";

	private static final String NEW_PASSWORD = "una contraseña totalmente nueva";

	@Autowired
	private AccountChangeService account;

	@Autowired
	private SessionService sessions;

	@Autowired
	private AccessTokens accessTokens;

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
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	@MockitoBean
	private AccountEmailSender emails;

	private String email;

	private RequestOrigin origin;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		email = "cuenta-" + UUID.randomUUID() + "@example.com";
		origin = new RequestOrigin(
				InetAddress.ofLiteral("2001:db8:2::" + Integer.toHexString((int) (Math.random() * 65000))), "Prueba");
	}

	private UUID createUser(boolean withPassword) {
		return tx.execute(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.CUSTOMER, email));
			profiles.save(new UserProfile(user, "Laura", "Pérez"));
			if (withPassword) {
				credentials.save(new LoginCredentials(user, passwordEncoder.encode(PASSWORD)));
			}
			userRoles.save(new UserRole(user, roles.findByCode("customer").orElseThrow(), null));
			return user.getId();
		});
	}

	/** Inicia sesión y devuelve el identificador de esa sesión (el jti del token). */
	private UUID login(String password) {
		return UUID.fromString(accessTokens.decode(sessions.login(email, password, origin).accessToken()).getId());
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

	private String openReason(UUID sessionId) {
		return jdbc.queryForObject("select coalesce(revoke_reason::text, 'abierta') from security.auth_session where jti = ?",
				String.class, sessionId);
	}

	@Test
	void changingThePasswordClosesTheOtherSessionsAndWarns() {
		UUID userId = createUser(true);
		UUID other = login(PASSWORD);
		UUID current = login(PASSWORD);

		account.changePassword(userId, current, PASSWORD, NEW_PASSWORD, origin);

		assertThat(openReason(current)).isEqualTo("abierta");
		assertThat(openReason(other)).isEqualTo("password_change");
		assertThat(sessions.login(email, NEW_PASSWORD, origin).accessToken()).isNotBlank();
		verify(emails).sendPasswordChanged(email, "Laura");
	}

	@Test
	void aWrongCurrentPasswordCountsForTheLockout() {
		UUID userId = createUser(true);
		UUID current = login(PASSWORD);

		for (int i = 0; i < 5; i++) {
			assertThat(failure(() -> account.changePassword(userId, current, "no es esta", NEW_PASSWORD, origin)).getCode())
				.isEqualTo("invalid_current_password");
		}

		assertThat(failure(() -> account.changePassword(userId, current, PASSWORD, NEW_PASSWORD, origin)).getCode())
			.isEqualTo("account_locked");
		verify(emails, never()).sendPasswordChanged(anyString(), anyString());
	}

	@Test
	void theNewPasswordCannotBeARecentOne() {
		UUID userId = createUser(true);
		UUID current = login(PASSWORD);

		assertThat(failure(() -> account.changePassword(userId, current, PASSWORD, PASSWORD, origin)).getCode())
			.isEqualTo("password_recently_used");
	}

	@Test
	void anAccountWithoutPasswordIsSentToTheReset() {
		UUID userId = createUser(false);

		assertThat(failure(() -> account.changePassword(userId, UUID.randomUUID(), "cualquiera", NEW_PASSWORD, origin))
			.getCode()).isEqualTo("password_not_set");
	}

	@Test
	void theEmailChangesWithTheCodeAndTheOldOneIsWarned() {
		UUID userId = createUser(true);
		String newEmail = "nuevo-" + email;

		account.requestEmailChange(userId, newEmail, PASSWORD, origin);
		ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
		verify(emails).sendEmailChangeCode(eq(newEmail), eq("Laura"), code.capture());
		account.confirmEmailChange(userId, code.getValue());

		assertThat(users.findById(userId).orElseThrow().getEmail()).isEqualTo(newEmail);
		verify(emails).sendEmailChanged(email, "Laura", "n***@example.com");
		assertThat(sessions.login(newEmail, PASSWORD, origin).accessToken()).isNotBlank();
	}

	@Test
	void anEmailInUseGetsANoticeInsteadOfACode() {
		createUser(true);
		String taken = email;
		email = "otra-" + UUID.randomUUID() + "@example.com";
		UUID userId = createUser(true);

		account.requestEmailChange(userId, taken, PASSWORD, origin);

		verify(emails).sendEmailInUse(taken);
		verify(emails, never()).sendEmailChangeCode(anyString(), anyString(), anyString());
	}

	@Test
	void theSameEmailOrAWrongCodeAreRejected() {
		UUID userId = createUser(true);

		assertThat(failure(() -> account.requestEmailChange(userId, email.toUpperCase(), PASSWORD, origin)).getCode())
			.isEqualTo("same_email");
		account.requestEmailChange(userId, "nuevo-" + email, PASSWORD, origin);
		assertThat(failure(() -> account.confirmEmailChange(userId, "000000")).getCode()).isIn("invalid_code");
		clock.advance(Duration.ofMinutes(16));
		ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
		verify(emails).sendEmailChangeCode(anyString(), anyString(), code.capture());
		assertThat(failure(() -> account.confirmEmailChange(userId, code.getValue())).getCode()).isEqualTo("invalid_code");
		assertThat(users.findById(userId).orElseThrow().getEmail()).isEqualTo(email);
	}

	@Test
	void anEmailTakenAfterTheCodeIsAConflict() {
		UUID userId = createUser(true);
		String newEmail = "disputado-" + email;
		account.requestEmailChange(userId, newEmail, PASSWORD, origin);
		ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
		verify(emails).sendEmailChangeCode(eq(newEmail), anyString(), code.capture());
		email = newEmail;
		createUser(true);

		assertThat(failure(() -> account.confirmEmailChange(userId, code.getValue())).getCode()).isEqualTo("email_taken");
	}

}
