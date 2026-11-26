package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.net.InetAddress;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import co.distrialdana.security.persistence.LegalDocumentRepository;
import co.distrialdana.security.persistence.LoginCredentials;
import co.distrialdana.security.persistence.LoginCredentialsRepository;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;
import co.distrialdana.security.persistence.UserRole;
import co.distrialdana.security.persistence.UserRoleRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

/** El token de Google se simula: su validación tiene sus propias pruebas en GoogleIdTokensTests. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class GoogleLoginServiceTests {

	private static final String PASSWORD = "la contraseña de siempre";

	private static final String ID_TOKEN = "token-de-google-simulado";

	@Autowired
	private GoogleLoginService google;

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
	private LegalDocumentRepository documents;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	@MockitoBean
	private GoogleIdTokens googleTokens;

	@MockitoBean
	private AccountEmailSender emails;

	private String email;

	private String subject;

	private RequestOrigin origin;

	private Set<Long> documentIds;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		email = "google-" + UUID.randomUUID() + "@example.com";
		subject = "google-" + UUID.randomUUID();
		origin = new RequestOrigin(InetAddress.ofLiteral("2001:db8:1::" + Integer.toHexString((int) (Math.random() * 65000))),
				"Prueba");
		documentIds = SecurityTestSupport.currentDocuments(documents);
		googleSays(subject, email);
	}

	private void googleSays(String googleSubject, String googleEmail) {
		when(googleTokens.verify(ID_TOKEN)).thenReturn(new GoogleIdentity(googleSubject, googleEmail, "Laura", "Pérez"));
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

	private ApiException failure(Runnable action) {
		try {
			action.run();
		}
		catch (ApiException ex) {
			return ex;
		}
		throw new AssertionError("Se esperaba un error");
	}

	private long count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Long.class, args);
	}

	@Test
	void aNewEmailNeedsThePolicyAndSavesNothingBefore() {
		ApiException missing = failure(() -> google.login(ID_TOKEN, null, origin));

		assertThat(missing.getCode()).isEqualTo("policy_acceptance_required");
		assertThat(count("select count(*) from security.app_user where email = ?::citext", email)).isZero();
		assertThat(count("select count(*) from security.login_attempt where email_attempted = ?::citext", email)).isZero();
	}

	@Test
	void aNewEmailWithThePolicyCreatesAnActiveCustomer() {
		SessionTokens tokens = google.login(ID_TOKEN, documentIds, origin);

		assertThat(tokens.accessToken()).isNotBlank();
		Map<String, Object> user = jdbc.queryForMap("""
				select u.app_user_id, s.code as status, u.email_verified_at is not null as verified,
				       p.first_name, p.last_name
				from security.app_user u join security.user_status s using (user_status_id)
				join security.user_profile p using (app_user_id)
				where u.email = ?::citext
				""", email);
		assertThat(user).containsEntry("status", "active")
			.containsEntry("verified", true)
			.containsEntry("first_name", "Laura")
			.containsEntry("last_name", "Pérez");
		UUID userId = (UUID) user.get("app_user_id");
		assertThat(userRoles.findRoleCodes(userId)).containsExactly("customer");
		assertThat(credentials.findById(userId)).isEmpty();
		assertThat(count("select count(*) from security.policy_acceptance where app_user_id = ?", userId))
			.isEqualTo(documentIds.size());
		assertThat(jdbc.queryForObject(
				"select provider_user_id from security.oauth_account where app_user_id = ? and last_used_at is not null",
				String.class, userId)).isEqualTo(subject);
	}

	@Test
	void theLinkFollowsGoogleEvenIfTheEmailChanges() {
		google.login(ID_TOKEN, documentIds, origin);
		UUID userId = users.findByEmail(email).orElseThrow().getId();
		String newEmail = "cambiado-" + email;
		googleSays(subject, newEmail);

		google.login(ID_TOKEN, null, origin);

		assertThat(jdbc.queryForObject("select email::text from security.oauth_account where app_user_id = ?",
				String.class, userId)).isEqualTo(newEmail);
		assertThat(users.findByEmail(newEmail)).isEmpty();
	}

	@Test
	void anExistingAccountIsLinkedAndKeepsItsPassword() {
		UUID userId = createUser("active", true);

		google.login(ID_TOKEN, null, origin);

		assertThat(count("select count(*) from security.oauth_account where app_user_id = ?", userId)).isOne();
		assertThat(sessions.login(email, PASSWORD, origin).accessToken()).isNotBlank();
	}

	@Test
	void aPendingAccountIsActivatedAndLosesThePassword() {
		UUID userId = createUser("pending_activation", true);

		google.login(ID_TOKEN, null, origin);

		assertThat(jdbc.queryForObject("""
				select s.code from security.app_user u join security.user_status s using (user_status_id)
				where u.app_user_id = ?
				""", String.class, userId)).isEqualTo("active");
		assertThat(credentials.findById(userId)).isEmpty();
		assertThat(jdbc.queryForList("select reason from security.user_status_history where app_user_id = ?",
				String.class, userId)).contains("Activó la cuenta al entrar con Google");
		assertThat(failure(() -> sessions.login(email, PASSWORD, origin)).getCode()).isEqualTo("invalid_credentials");
	}

	@Test
	void aSuspendedAccountCannotEnter() {
		createUser("suspended", true);

		assertThat(failure(() -> google.login(ID_TOKEN, null, origin)).getCode()).isEqualTo("account_inactive");
		assertThat(count("""
				select count(*) from security.login_attempt
				where email_attempted = ?::citext and failure_reason = 'account_inactive'
				""", email)).isOne();
	}

	@Test
	void thePasswordLockoutDoesNotStopGoogle() {
		createUser("active", true);
		for (int i = 0; i < 5; i++) {
			failure(() -> sessions.login(email, "mala", origin));
		}
		assertThat(failure(() -> sessions.login(email, PASSWORD, origin)).getCode()).isEqualTo("account_locked");

		assertThat(google.login(ID_TOKEN, null, origin).accessToken()).isNotBlank();
	}

	@Test
	void anotherGoogleAccountForTheSameUserIsAConflict() {
		createUser("active", true);
		google.login(ID_TOKEN, null, origin);
		googleSays("otra-cuenta-" + subject, email);

		assertThat(failure(() -> google.login(ID_TOKEN, null, origin)).getCode()).isEqualTo("google_account_mismatch");
	}

	@Test
	void theIpLimitAlsoCountsGoogle() {
		createUser("active", true);
		for (int i = 0; i < SessionService.MAX_ATTEMPTS_PER_IP; i++) {
			google.login(ID_TOKEN, null, origin);
		}

		assertThat(failure(() -> google.login(ID_TOKEN, null, origin)).getCode()).isEqualTo("too_many_attempts");
	}

}
