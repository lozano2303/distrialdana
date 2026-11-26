package co.distrialdana.security.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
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
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.UserRole;
import co.distrialdana.security.persistence.UserRoleRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import co.distrialdana.security.service.AccessTokens;

/** Las rutas del administrador: solo entra quien tiene el rol admin en el token (HU-SEC-005 CA3). */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class AdminControllerTests {

	private static final String BASE = "/api/v1/security";

	@Autowired
	private MockMvcTester mvc;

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
	private TransactionTemplate tx;

	@Autowired
	private MutableClock clock;

	private UUID advisor;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		advisor = tx.execute(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.INTERNAL,
					"admin-web-" + UUID.randomUUID() + "@example.com"));
			userRoles.save(new UserRole(user, roles.findByCode("sales_advisor").orElseThrow(), null));
			return user.getId();
		});
	}

	private String token(UUID userId, String... roleCodes) {
		return accessTokens.issue(userId, UUID.randomUUID(), List.of(roleCodes), clock.instant());
	}

	private MvcTestResult putRoles(String token, String json, String ifMatch) {
		var request = mvc.put()
			.uri(BASE + "/users/{userId}/roles", advisor)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json);
		if (ifMatch != null) {
			request = request.header(HttpHeaders.IF_MATCH, ifMatch);
		}
		return request.exchange();
	}

	@Test
	void anAdminReplacesTheRoles() {
		String admin = token(advisor, "admin");

		MvcTestResult result = putRoles(admin, "{\"roles\": [\"billing\"]}", null);

		assertThat(result).hasStatus(HttpStatus.NO_CONTENT).headers().containsHeader(HttpHeaders.ETAG);
		assertThat(userRoles.findRoleCodes(advisor)).containsExactly("billing");
		String tag = result.getResponse().getHeader(HttpHeaders.ETAG);
		assertThat(putRoles(admin, "{\"roles\": [\"treasury\"]}", "\"otra-version\""))
			.hasStatus(HttpStatus.PRECONDITION_FAILED);
		assertThat(putRoles(admin, "{\"roles\": [\"treasury\"]}", tag)).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void anyOtherRoleIsForbidden() {
		String advisorToken = token(advisor, "sales_advisor");

		assertThat(putRoles(advisorToken, "{\"roles\": [\"admin\"]}", null)).hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("forbidden"));
		assertThat(mvc.get().uri(BASE + "/roles").header(HttpHeaders.AUTHORIZATION, "Bearer " + advisorToken).exchange())
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(putRoles("no-es-un-token", "{\"roles\": [\"admin\"]}", null)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(userRoles.findRoleCodes(advisor)).containsExactly("sales_advisor");
	}

	@Test
	void badRequestsAreProblems() {
		String admin = token(advisor, "admin");

		assertThat(putRoles(admin, "{\"roles\": []}", null)).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("validation_failed"));
		assertThat(putRoles(admin, "{\"roles\": [\"customer\"]}", null)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("role_not_allowed"));
		assertThat(mvc.put()
			.uri(BASE + "/users/{userId}/roles", UUID.randomUUID())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\": [\"billing\"]}")
			.exchange()).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void anAdminSeesTheCatalog() {
		assertThat(mvc.get().uri(BASE + "/roles").header(HttpHeaders.AUTHORIZATION, "Bearer " + token(advisor, "admin"))
			.exchange()).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(7))
			.hasPathSatisfying("$.items[0].userType", value -> value.assertThat().isEqualTo("internal"))
			.hasPathSatisfying("$.items[0].permissions", value -> value.assertThat().asList().isEmpty());
	}

}
