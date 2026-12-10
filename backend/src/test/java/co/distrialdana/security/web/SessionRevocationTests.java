package co.distrialdana.security.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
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
import co.distrialdana.security.service.AccessTokens;
import co.distrialdana.security.service.AccountEmailSender;
import co.distrialdana.security.service.RequestOrigin;
import co.distrialdana.security.service.SessionService;

/**
 * Una sesión cerrada deja de servir al momento y cerrar otras sesiones pide la contraseña (ADR-006, actualización del
 * 2026-12-07; HU-SEC-004 CA4 y CA5).
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@org.springframework.test.context.event.RecordApplicationEvents
class SessionRevocationTests {

	private static final String ME = "/api/v1/security/me";

	private static final String REAUTH = "/api/v1/security/auth/reauthenticate";

	private static final String PASSWORD = "una frase larga de prueba";

	@Autowired
	private MockMvcTester mvc;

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
	private MutableClock clock;

	@MockitoBean
	private AccountEmailSender emails;

	@Autowired
	private org.springframework.test.context.event.ApplicationEvents published;

	private String email;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		email = "revocar-" + UUID.randomUUID() + "@example.com";
		createUser(email, true);
	}

	private void createUser(String address, boolean withPassword) {
		tx.executeWithoutResult(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.CUSTOMER, address));
			profiles.save(new UserProfile(user, "Laura", "Pérez"));
			if (withPassword) {
				credentials.save(new LoginCredentials(user, passwordEncoder.encode(PASSWORD)));
			}
			userRoles.save(new UserRole(user, roles.findByCode("customer").orElseThrow(), null));
		});
	}

	private String login() {
		RequestOrigin origin = new RequestOrigin(InetAddress.ofLiteral("203.0.113." + (1 + (int) (Math.random() * 250))),
				"curl/8.5.0");
		return sessions.login(email, PASSWORD, origin).accessToken();
	}

	private String jti(String token) {
		return accessTokens.decode(token).getId();
	}

	private MvcTestResult me(String token) {
		return mvc.get().uri(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
	}

	private MvcTestResult reauthenticate(String token, String password, String purpose) {
		return mvc.post()
			.uri(REAUTH)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"password\":\"" + password + "\",\"purpose\":\"" + purpose + "\"}")
			.exchange();
	}

	private String reauthToken(String token) {
		MvcTestResult result = reauthenticate(token, PASSWORD, "sessions");
		assertThat(result).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.expiresIn", value -> value.assertThat().isEqualTo(120));
		return com.jayway.jsonpath.JsonPath.read(new String(result.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8), "$.reauthToken");
	}

	private MvcTestResult close(String token, String sessionToClose, String reauth) {
		var request = mvc.delete().uri(ME + "/sessions/{id}", jti(sessionToClose)).header(HttpHeaders.AUTHORIZATION,
				"Bearer " + token);
		if (reauth != null) {
			request = request.header("X-Reauth-Token", reauth);
		}
		return request.exchange();
	}

	@Test
	void aSessionClosedFromAnotherDeviceStopsWorkingAtOnce() {
		String phone = login();
		String laptop = login();
		assertThat(me(phone)).hasStatus(HttpStatus.OK);

		assertThat(close(laptop, phone, reauthToken(laptop))).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(me(phone)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(me(laptop)).hasStatus(HttpStatus.OK);
	}

	@Test
	void closingAllTheOthersAndChangingThePasswordAlsoEndThemAtOnce() {
		String phone = login();
		String tablet = login();
		String laptop = login();
		assertThat(me(phone)).hasStatus(HttpStatus.OK);

		assertThat(mvc.post()
			.uri(ME + "/sessions/revoke-all")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + laptop)
			.header("X-Reauth-Token", reauthToken(laptop))
			.exchange()).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(me(phone)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(me(tablet)).hasStatus(HttpStatus.UNAUTHORIZED);

		String desktop = login();
		assertThat(me(desktop)).hasStatus(HttpStatus.OK);
		assertThat(mvc.post()
			.uri(ME + "/password")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + laptop)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"otra frase larga distinta\"}")
			.exchange()).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(me(desktop)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(me(laptop)).hasStatus(HttpStatus.OK);
	}

	@Test
	void aTokenOfASessionThatDoesNotExistIsRefused() {
		UUID userId = users.findByEmail(email).orElseThrow().getId();
		String invented = accessTokens.issue(userId, UUID.randomUUID(), java.util.List.of("customer"), clock.instant());

		assertThat(me(invented)).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void closingAnotherSessionAsksForThePasswordAgain() {
		String phone = login();
		String laptop = login();

		assertThat(close(laptop, phone, null)).hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("reauthentication_required"));
		assertThat(close(laptop, phone, "no.es.un-token")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.post()
			.uri(ME + "/sessions/revoke-all")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + laptop)
			.exchange()).hasStatus(HttpStatus.FORBIDDEN);

		assertThat(reauthenticate(laptop, "no es la contraseña", "sessions"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_current_password"));
		assertThat(me(phone)).hasStatus(HttpStatus.OK);
	}

	@Test
	void theReauthTokenOnlyServesItsOwnSessionAndForTwoMinutes() {
		String phone = login();
		String laptop = login();
		String phonesReauth = reauthToken(phone);

		// El de otra sesión no sirve
		assertThat(close(laptop, phone, phonesReauth)).hasStatus(HttpStatus.FORBIDDEN);

		String laptopsReauth = reauthToken(laptop);
		clock.advance(Duration.ofMinutes(2).plusSeconds(1));
		assertThat(close(laptop, phone, laptopsReauth)).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void signingIsNotForEveryone() {
		String laptop = login();

		assertThat(reauthenticate(laptop, PASSWORD, "signing")).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void anAccountWithoutPasswordClosesSessionsWithoutIt() {
		email = "solo-google-" + UUID.randomUUID() + "@example.com";
		createUser(email, false);
		AppUser user = users.findByEmail(email).orElseThrow();
		RequestOrigin origin = new RequestOrigin(InetAddress.ofLiteral("203.0.113.9"), "curl/8.5.0");
		String phone = sessions.openSession(user, email, origin).accessToken();
		String laptop = sessions.openSession(user, email, origin).accessToken();

		assertThat(reauthenticate(laptop, PASSWORD, "sessions")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("password_not_set"));
		assertThat(close(laptop, phone, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(me(phone)).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void failingThePasswordUntilTheAccountLocksClosesThatSessionOnly() {
		String phone = login();
		String laptop = login();

		for (int attempt = 1; attempt < 5; attempt++) {
			assertThat(reauthenticate(laptop, "no es la contraseña", "sessions"))
				.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		}
		// El intento que bloquea la cuenta cierra la sesión que lo hizo: quizá no es del dueño (HU-SEC-004 CA6)
		assertThat(reauthenticate(laptop, "no es la contraseña", "sessions")).hasStatus(HttpStatus.UNAUTHORIZED)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("session_closed"));

		assertThat(me(laptop)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(me(phone)).hasStatus(HttpStatus.OK);
		assertThat(published.stream(co.distrialdana.security.SessionClosedAfterFailedReauth.class))
			.singleElement()
			.satisfies(event -> assertThat(event.device()).isEqualTo("Dispositivo desconocido"));
		// El aviso es otro: no el de "intentos fallidos de entrar"
		assertThat(published.stream(co.distrialdana.security.AccountLocked.class)).isEmpty();
	}

}
