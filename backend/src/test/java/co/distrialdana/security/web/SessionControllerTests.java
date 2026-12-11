package co.distrialdana.security.web;

import static org.assertj.core.api.Assertions.assertThat;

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
import co.distrialdana.security.service.AccountEmailSender;
import jakarta.servlet.http.Cookie;

/** Las rutas de sesión tal como las usan la web (cookie) y la app de campo (cuerpo). */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class SessionControllerTests {

	private static final String AUTH = "/api/v1/security/auth";

	private static final String PASSWORD = "una frase larga de prueba";

	@Autowired
	private MockMvcTester mvc;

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

	private String ip;

	@BeforeEach
	void createUser() {
		clock.set(Instant.now());
		email = "web-sesion-" + UUID.randomUUID() + "@example.com";
		ip = "198.51.100." + (1 + (int) (Math.random() * 250));
		tx.executeWithoutResult(status -> {
			AppUser user = users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.CUSTOMER, email));
			profiles.save(new UserProfile(user, "Laura", "Pérez"));
			credentials.save(new LoginCredentials(user, passwordEncoder.encode(PASSWORD)));
			userRoles.save(new UserRole(user, roles.findByCode("customer").orElseThrow(), null));
		});
	}

	private MvcTestResult login(String password, String clientType) {
		var request = mvc.post()
			.uri(AUTH + "/login")
			.with(r -> {
				r.setRemoteAddr(ip);
				return r;
			})
			.header("X-Requested-With", "XMLHttpRequest")
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email": "%s", "password": "%s"}
					""".formatted(email, password));
		if (clientType != null) {
			request = request.header("X-Client-Type", clientType);
		}
		return request.exchange();
	}

	private static String json(MvcTestResult result, String field) {
		String body;
		try {
			body = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		}
		catch (java.io.UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
		int start = body.indexOf("\"" + field + "\":\"") + field.length() + 4;
		return body.substring(start, body.indexOf('"', start));
	}

	@Test
	void theWebGetsTheRefreshTokenInAStrictHttpOnlyCookie() {
		MvcTestResult result = login(PASSWORD, null);

		assertThat(result).hasStatusOk()
			.bodyJson()
			.hasPathSatisfying("$.expiresIn", value -> value.assertThat().isEqualTo(900))
			.doesNotHavePath("$.refreshToken");
		String cookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
		assertThat(cookie).startsWith("refresh_token=")
			.contains("Path=/api/v1/security/auth", "HttpOnly", "Secure", "SameSite=Strict")
			// 7 días, menos lo que tarda la petición
			.containsPattern("Max-Age=60479\\d|Max-Age=604800");
	}

	@Test
	void theFieldAppGetsTheRefreshTokenInTheBodyAndNoCookie() {
		MvcTestResult result = login(PASSWORD, "field-app");

		assertThat(result).hasStatusOk().bodyJson().hasPath("$.refreshToken");
		assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();

		MvcTestResult refreshed = mvc.post()
			.uri(AUTH + "/refresh")
			.header("X-Requested-With", "XMLHttpRequest")
			.header("X-Client-Type", "field-app")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"refreshToken\": \"%s\"}".formatted(json(result, "refreshToken")))
			.exchange();
		assertThat(refreshed).hasStatusOk().bodyJson().hasPath("$.refreshToken");
	}

	@Test
	void withTheAccessTokenMeWorksAndLogoutEndsTheSession() {
		MvcTestResult logged = login(PASSWORD, null);
		String access = json(logged, "accessToken");
		String cookieValue = logged.getResponse().getCookie("refresh_token").getValue();

		assertThat(mvc.get().uri("/api/v1/security/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access).exchange())
			.hasStatusOk()
			.bodyJson()
			.hasPathSatisfying("$.email", value -> value.assertThat().isEqualTo(email))
			.hasPathSatisfying("$.userType", value -> value.assertThat().isEqualTo("customer"))
			.hasPathSatisfying("$.roles[0]", value -> value.assertThat().isEqualTo("customer"))
			.hasPathSatisfying("$.firstName", value -> value.assertThat().isEqualTo("Laura"))
			.hasPathSatisfying("$.hasPassword", value -> value.assertThat().isEqualTo(true));

		MvcTestResult refreshed = mvc.post()
			.uri(AUTH + "/refresh")
			.header("X-Requested-With", "XMLHttpRequest")
			.cookie(new Cookie("refresh_token", cookieValue))
			.exchange();
		assertThat(refreshed).hasStatusOk();
		String newCookie = refreshed.getResponse().getCookie("refresh_token").getValue();

		MvcTestResult out = mvc.post()
			.uri(AUTH + "/logout")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + access)
			.header("X-Requested-With", "XMLHttpRequest")
			.exchange();
		assertThat(out).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(out.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("refresh_token=;", "Max-Age=0");

		assertThat(mvc.post()
			.uri(AUTH + "/refresh")
			.header("X-Requested-With", "XMLHttpRequest")
			.cookie(new Cookie("refresh_token", newCookie))
			.exchange()).hasStatus(HttpStatus.UNAUTHORIZED)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_refresh_token"));
	}

	@Test
	void withoutXRequestedWithTheCookieRoutesRefuse() {
		MvcTestResult result = mvc.post()
			.uri(AUTH + "/login")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, PASSWORD))
			.exchange();

		assertThat(result).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("requested_with_required"));
		assertThat(mvc.post().uri(AUTH + "/refresh").header("X-Requested-With", "XMLHttpRequest").exchange())
			.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void aLockedAccountAnswers423WithRetryAfter() {
		for (int i = 0; i < 5; i++) {
			assertThat(login("mala " + i, null)).hasStatus(HttpStatus.UNAUTHORIZED)
				.bodyJson()
				.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_credentials"));
		}

		MvcTestResult locked = login(PASSWORD, null);

		assertThat(locked).hasStatus(HttpStatus.LOCKED)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("account_locked"));
		assertThat(Long.parseLong(locked.getResponse().getHeader(HttpHeaders.RETRY_AFTER))).isBetween(840L, 900L);
	}

	@Test
	void aBadTokenIsA401Problem() {
		MvcTestResult result = mvc.get()
			.uri("/api/v1/security/me")
			.header(HttpHeaders.AUTHORIZATION, "Bearer no.es.un.token")
			.exchange();

		assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED)
			.hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("unauthorized"))
			.hasPathSatisfying("$.title", value -> value.assertThat().isEqualTo("Inicia sesión"));
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Bearer");
	}

	/** Hallazgo F-07 de las pruebas de ruptura: las validaciones sin mensaje propio respondían en inglés. */
	@Test
	void aTooLongPasswordIsExplainedInSpanish() {
		assertThat(login("x".repeat(200), null)).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.errors[0].message",
					value -> value.assertThat().asString().doesNotContain("must be").contains("entre"));
	}

}
