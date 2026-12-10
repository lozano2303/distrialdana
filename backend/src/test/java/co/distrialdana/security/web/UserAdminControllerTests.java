package co.distrialdana.security.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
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

/** Lo que hace el administrador con los usuarios y la auditoría. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class UserAdminControllerTests {

	private static final String BASE = "/api/v1/security";

	private static final String PASSWORD = "una frase larga de prueba";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private AccessTokens accessTokens;

	@Autowired
	private TestSessions testSessions;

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
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	@MockitoBean
	private AccountEmailSender emails;

	private String tag;

	private UUID admin;

	private String adminToken;

	private UUID target;

	private String targetEmail;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		tag = UUID.randomUUID().toString().substring(0, 8);
		admin = createUser("jefe-" + tag, "active", "admin");
		adminToken = testSessions.issue(admin, List.of("admin"), clock.instant());
		targetEmail = "persona-" + tag + "@example.com";
		target = createUser("persona-" + tag, "active", "billing");
	}

	private UUID createUser(String name, String status, String role) {
		return tx.execute(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode(status).orElseThrow(), UserType.INTERNAL,
					name + "@example.com"));
			profiles.save(new UserProfile(user, "Nombre " + name, "Apellido"));
			credentials.save(new LoginCredentials(user, passwordEncoder.encode(PASSWORD)));
			userRoles.save(new UserRole(user, roles.findByCode(role).orElseThrow(), null));
			return user.getId();
		});
	}

	private MvcTestResult get(String uri, Object... vars) {
		return mvc.get().uri(BASE + uri, vars).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken).exchange();
	}

	private String etag(UUID userId) {
		return get("/users/{id}", userId).getResponse().getHeader(HttpHeaders.ETAG);
	}

	private MvcTestResult status(UUID userId, String status, String ifMatch) {
		var request = mvc.post()
			.uri(BASE + "/users/{id}/status", userId)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"status\": \"%s\", \"reason\": \"Prueba automática\"}".formatted(status));
		if (ifMatch != null) {
			request = request.header(HttpHeaders.IF_MATCH, ifMatch);
		}
		return request.exchange();
	}

	private RequestOrigin origin() {
		return new RequestOrigin(SecurityTestSupport.randomIpv6(),
				"Prueba");
	}

	@Test
	void searchFiltersAndPages() {
		assertThat(get("/users?q={q}", "persona-" + tag)).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(1))
			.hasPathSatisfying("$.items[0].email", value -> value.assertThat().isEqualTo(targetEmail))
			.hasPathSatisfying("$.items[0].roles[0]", value -> value.assertThat().isEqualTo("billing"))
			.hasPathSatisfying("$.page.totalElements", value -> value.assertThat().isEqualTo(1));
		assertThat(get("/users?q={q}&role=admin", tag)).bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(1))
			.hasPathSatisfying("$.items[0].userId", value -> value.assertThat().isEqualTo(admin.toString()));
		assertThat(get("/users?q={q}&status=suspended", tag)).bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(0));
		assertThat(get("/users?q={q}&size=1&page=1&sort=email,asc", tag)).bodyJson()
			.hasPathSatisfying("$.items[0].email", value -> value.assertThat().isEqualTo(targetEmail))
			.hasPathSatisfying("$.page.totalPages", value -> value.assertThat().isEqualTo(2));
		assertThat(get("/users?q=%25")).hasStatus(HttpStatus.OK);
		assertThat(get("/users?sort=password,asc")).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_sort"));
		assertThat(get("/users?size=500")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void lockedAccountsAreFoundAndUnlocked() {
		for (int i = 0; i < 5; i++) {
			try {
				sessions.login(targetEmail, "mala", origin());
			}
			catch (ApiException expected) {
				// cinco fallos bloquean la cuenta
			}
		}
		assertThat(get("/users?q={q}&status=locked", tag)).bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(1))
			.hasPathSatisfying("$.items[0].lockedUntil", value -> value.assertThat().isNotNull());

		assertThat(mvc.post()
			.uri(BASE + "/users/{id}/unlock", target)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
			.exchange()).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(sessions.login(targetEmail, PASSWORD, origin()).accessToken()).isNotBlank();
		assertThat(get("/audit-log?entityId={id}&module=security", target)).bodyJson()
			.hasPathSatisfying("$.items[0].action", value -> value.assertThat().isEqualTo("user.unlock"))
			.hasPathSatisfying("$.items[0].oldValues.lockedUntil", value -> value.assertThat().isNotNull());
		assertThat(mvc.post()
			.uri(BASE + "/users/{id}/unlock", UUID.randomUUID())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
			.exchange()).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void suspendingNeedsTheVersionAndClosesTheSessions() {
		String open = sessions.login(targetEmail, PASSWORD, origin()).accessToken();
		String version = etag(target);

		assertThat(status(target, "suspended", null)).hasStatus(HttpStatus.PRECONDITION_REQUIRED);
		assertThat(status(target, "suspended", "\"vieja\"")).hasStatus(HttpStatus.PRECONDITION_FAILED);
		MvcTestResult suspended = status(target, "suspended", version);
		assertThat(suspended).hasStatus(HttpStatus.NO_CONTENT);

		String jti = accessTokens.decode(open).getId();
		assertThat(jdbc.queryForObject("select revoke_reason::text from security.auth_session where jti = ?",
				String.class, UUID.fromString(jti))).isEqualTo("admin_action");
		assertThat(jdbc.queryForObject("""
				select reason from security.user_status_history where app_user_id = ? and changed_by = ?
				""", String.class, target, admin)).isEqualTo("Prueba automática");

		String newVersion = suspended.getResponse().getHeader(HttpHeaders.ETAG);
		assertThat(newVersion).isEqualTo(etag(target)).isNotEqualTo(version);
		assertThat(status(target, "active", newVersion)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(get("/audit-log?entityId={id}&limit=1", target)).bodyJson()
			.hasPathSatisfying("$.items[0].newValues.status", value -> value.assertThat().isEqualTo("active"))
			.hasPathSatisfying("$.nextCursor", value -> value.assertThat().isNotNull());
	}

	@Test
	void theRolesUseTheSameVersion() {
		String version = etag(target);
		status(target, "suspended", version);

		assertThat(mvc.put()
			.uri(BASE + "/users/{id}/roles", target)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
			.header(HttpHeaders.IF_MATCH, version)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\": [\"treasury\"]}")
			.exchange()).hasStatus(HttpStatus.PRECONDITION_FAILED);
		assertThat(mvc.put()
			.uri(BASE + "/users/{id}/roles", target)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
			.header(HttpHeaders.IF_MATCH, etag(target))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\": [\"treasury\"]}")
			.exchange()).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void statusRulesProtectThePlatform() {
		assertThat(status(admin, "suspended", etag(admin))).bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("cannot_change_own_status"));

		UUID pending = createUser("pendiente-" + tag, "pending_activation", "billing");
		assertThat(status(pending, "active", etag(pending))).bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_status_change"));
		assertThat(status(pending, "inactive", etag(pending))).hasStatus(HttpStatus.NO_CONTENT);

		// Otro administrador, que queda como único activo además de quien hace el cambio
		UUID other = createUser("otro-jefe-" + tag, "active", "admin");
		jdbc.update("""
				delete from security.user_role
				where role_id = (select role_id from security.role where code = 'admin') and app_user_id not in (?, ?)
				""", admin, other);
		jdbc.update("update security.app_user set user_status_id = (select user_status_id from security.user_status "
				+ "where code = 'suspended') where app_user_id = ?", admin);
		assertThat(status(other, "suspended", etag(other))).bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("last_admin"));
		assertThat(status(UUID.randomUUID(), "active", "\"x\"")).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void theAuditLogFiltersByWholeDaysInColombianTime() {
		status(target, "suspended", etag(target));
		java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("America/Bogota"));

		assertThat(get("/audit-log?entityId={id}&from={d}&to={d}", target, today, today)).bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(1));
		assertThat(get("/audit-log?entityId={id}&from={d}", target, today.plusDays(1))).bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(0));
		assertThat(get("/audit-log?entityId={id}&to={d}", target, today.minusDays(1))).bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(0));
		assertThat(get("/audit-log?from={a}&to={b}", today, today.minusDays(1))).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_date_range"));
	}

	@Test
	void theAuditLogPagesByCursor() throws java.io.UnsupportedEncodingException {
		String version = etag(target);
		version = status(target, "suspended", version).getResponse().getHeader(HttpHeaders.ETAG);
		version = status(target, "active", version).getResponse().getHeader(HttpHeaders.ETAG);
		status(target, "inactive", version);

		MvcTestResult first = get("/audit-log?entityId={id}&limit=2", target);
		assertThat(first).bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(2))
			.hasPathSatisfying("$.items[0].newValues.status", value -> value.assertThat().isEqualTo("inactive"))
			.hasPathSatisfying("$.items[0].userId", value -> value.assertThat().isEqualTo(admin.toString()));
		String cursor = com.jayway.jsonpath.JsonPath.read(first.getResponse().getContentAsString(), "$.nextCursor");

		assertThat(get("/audit-log?entityId={id}&limit=2&after={c}", target, cursor)).bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(1))
			.hasPathSatisfying("$.items[0].newValues.status", value -> value.assertThat().isEqualTo("suspended"))
			.hasPathSatisfying("$.nextCursor", value -> value.assertThat().isNull());
		assertThat(get("/audit-log?after=no-es-cursor")).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_cursor"));
	}

	@Test
	void onlyAdminsGetIn() {
		String billing = testSessions.issue(target, List.of("billing"), clock.instant());

		assertThat(mvc.get().uri(BASE + "/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + billing).exchange())
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.get().uri(BASE + "/audit-log").header(HttpHeaders.AUTHORIZATION, "Bearer " + billing).exchange())
			.hasStatus(HttpStatus.FORBIDDEN);
	}

}
