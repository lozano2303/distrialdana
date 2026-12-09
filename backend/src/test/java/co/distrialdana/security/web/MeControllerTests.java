package co.distrialdana.security.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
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

/** Las rutas de /me para cambiar la contraseña y ver o cerrar mis sesiones. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class MeControllerTests {

	private static final String ME = "/api/v1/security/me";

	private static final String PASSWORD = "una frase larga de prueba";

	private static final String NEW_PASSWORD = "otra frase larga distinta";

	private static final String CHROME = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/131.0 Safari/537.36";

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

	private String email;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		email = "me-" + UUID.randomUUID() + "@example.com";
		tx.executeWithoutResult(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.CUSTOMER, email));
			profiles.save(new UserProfile(user, "Laura", "Pérez"));
			credentials.save(new LoginCredentials(user, passwordEncoder.encode(PASSWORD)));
			userRoles.save(new UserRole(user, roles.findByCode("customer").orElseThrow(), null));
		});
	}

	private String login(String userAgent) {
		RequestOrigin origin = new RequestOrigin(InetAddress.ofLiteral("203.0.113." + (1 + (int) (Math.random() * 250))),
				userAgent);
		return sessions.login(email, PASSWORD, origin).accessToken();
	}

	private String jti(String token) {
		return accessTokens.decode(token).getId();
	}

	/** Cerrar otras sesiones pide la contraseña otra vez (ADR-006). */
	private String reauth(String token) {
		byte[] body = mvc.post()
			.uri("/api/v1/security/auth/reauthenticate")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"password\":\"" + PASSWORD + "\",\"purpose\":\"sessions\"}")
			.exchange()
			.getResponse()
			.getContentAsByteArray();
		return com.jayway.jsonpath.JsonPath.read(new String(body, java.nio.charset.StandardCharsets.UTF_8), "$.reauthToken");
	}

	@Test
	void iSeeMySessionsAndCloseThem() {
		String phone = login("okhttp/4.12.0 (Linux; Android 14)");
		String other = login("curl/8.5.0");
		String current = login(CHROME);

		assertThat(mvc.get().uri(ME + "/sessions").header(HttpHeaders.AUTHORIZATION, "Bearer " + current).exchange())
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(3))
			.hasPathSatisfying("$.items[0].current", value -> value.assertThat().isEqualTo(true))
			.hasPathSatisfying("$.items[0].device", value -> value.assertThat().isEqualTo("Chrome en Windows"))
			.hasPathSatisfying("$.items[0].approximateIp", value -> value.assertThat().asString().startsWith("203.0.113.").endsWith(".x"))
			.hasPathSatisfying("$.items[1].current", value -> value.assertThat().isEqualTo(false));

		assertThat(mvc.delete()
			.uri(ME + "/sessions/{id}", jti(phone))
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + current)
			.header("X-Reauth-Token", reauth(current))
			.exchange()).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mvc.post()
			.uri(ME + "/sessions/revoke-all")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + current)
			.header("X-Reauth-Token", reauth(current))
			.exchange()).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(mvc.get().uri(ME + "/sessions").header(HttpHeaders.AUTHORIZATION, "Bearer " + current).exchange())
			.bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(1));
		assertThat(jti(other)).isNotEqualTo(jti(current));
	}

	@Test
	void someoneElsesSessionIsNotFound() {
		String mine = login(CHROME);
		email = "me-otra-" + UUID.randomUUID() + "@example.com";
		setUpOther();
		String theirs = login(CHROME);
		String reauth = reauth(mine);

		assertThat(mvc.delete()
			.uri(ME + "/sessions/{id}", jti(theirs))
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + mine)
			.header("X-Reauth-Token", reauth)
			.exchange()).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("not_found"));
		assertThat(mvc.delete()
			.uri(ME + "/sessions/{id}", UUID.randomUUID())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + mine)
			.header("X-Reauth-Token", reauth)
			.exchange()).hasStatus(HttpStatus.NOT_FOUND);
	}

	private void setUpOther() {
		tx.executeWithoutResult(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.CUSTOMER, email));
			profiles.save(new UserProfile(user, "Ana", "Gómez"));
			credentials.save(new LoginCredentials(user, passwordEncoder.encode(PASSWORD)));
			userRoles.save(new UserRole(user, roles.findByCode("customer").orElseThrow(), null));
		});
	}

	@Test
	void iChangeMyPasswordThroughTheApi() {
		String token = login(CHROME);

		assertThat(mvc.post()
			.uri(ME + "/password")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"currentPassword\": \"%s\", \"newPassword\": \"corta\"}".formatted(PASSWORD))
			.exchange()).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.errors[0].field", value -> value.assertThat().isEqualTo("newPassword"));
		assertThat(mvc.post()
			.uri(ME + "/password")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"currentPassword\": \"%s\", \"newPassword\": \"%s\"}".formatted(PASSWORD, NEW_PASSWORD))
			.exchange()).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mvc.post()
			.uri(ME + "/email")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"newEmail\": \"nuevo-%s\", \"password\": \"%s\"}".formatted(email, NEW_PASSWORD))
			.exchange()).hasStatus(HttpStatus.ACCEPTED);
		assertThat(mvc.post()
			.uri(ME + "/email/confirm")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\": \"12\"}")
			.exchange()).hasStatus(HttpStatus.BAD_REQUEST);
	}

}
