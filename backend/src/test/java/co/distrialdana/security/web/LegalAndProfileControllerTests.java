package co.distrialdana.security.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LegalDocument;
import co.distrialdana.security.persistence.LegalDocumentRepository;
import co.distrialdana.security.persistence.LegalDocumentType;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;
import co.distrialdana.security.persistence.UserRole;
import co.distrialdana.security.persistence.UserRoleRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import co.distrialdana.security.service.AccessTokens;
import co.distrialdana.security.service.AccountEmailSender;

/** Documentos legales vigentes, aceptar versiones y editar el perfil con If-Match. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class LegalAndProfileControllerTests {

	private static final String BASE = "/api/v1/security";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private AccessTokens accessTokens;

	@Autowired
	private LegalDocumentRepository documents;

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
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	@MockitoBean
	private AccountEmailSender emails;

	private Set<Long> currentIds;

	private UUID userId;

	private String token;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		currentIds = SecurityTestSupport.currentDocuments(documents);
		userId = createUser();
		token = accessTokens.issue(userId, UUID.randomUUID(), List.of("customer"), clock.instant());
	}

	private UUID createUser() {
		return tx.execute(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.CUSTOMER,
					"perfil-" + UUID.randomUUID() + "@example.com"));
			profiles.save(new UserProfile(user, "Laura", "Pérez"));
			userRoles.save(new UserRole(user, roles.findByCode("customer").orElseThrow(), null));
			return user.getId();
		});
	}

	private MvcTestResult getMe() {
		return mvc.get().uri(BASE + "/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
	}

	private String etag() {
		return getMe().getResponse().getHeader(HttpHeaders.ETAG);
	}

	private MvcTestResult patch(String json, String ifMatch) {
		var request = mvc.patch()
			.uri(BASE + "/me/profile")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json);
		if (ifMatch != null) {
			request = request.header(HttpHeaders.IF_MATCH, ifMatch);
		}
		return request.exchange();
	}

	private MvcTestResult accept(String idsJson) {
		return mvc.post()
			.uri(BASE + "/me/policy-acceptances")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"legalDocumentIds\": %s}".formatted(idsJson))
			.exchange();
	}

	@Test
	void anyoneSeesTheCurrentDocuments() {
		MvcTestResult result = mvc.get().uri(BASE + "/legal-documents/current").exchange();

		assertThat(result).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(currentIds.size()))
			.hasPathSatisfying("$.items[0].documentType", value -> value.assertThat().isEqualTo("privacy_policy"));
		assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("max-age=300", "public");
	}

	@Test
	void pendingPoliciesShrinkAsTheyAreAccepted() {
		List<Long> ids = currentIds.stream().sorted().toList();
		assertThat(getMe()).bodyJson()
			.hasPathSatisfying("$.pendingPolicies.length()", value -> value.assertThat().isEqualTo(ids.size()));

		assertThat(accept("[%d, %d]".formatted(ids.get(0), ids.get(1)))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(accept("[%d]".formatted(ids.get(0)))).hasStatus(HttpStatus.NO_CONTENT);

		assertThat(getMe()).bodyJson()
			.hasPathSatisfying("$.pendingPolicies.length()", value -> value.assertThat().isEqualTo(ids.size() - 2));
		assertThat(jdbc.queryForObject("select count(*) from security.policy_acceptance where app_user_id = ?",
				Long.class, userId)).isEqualTo(2L);
	}

	@Test
	void onlyCurrentVersionsCanBeAccepted() {
		Long old = tx.execute(t -> documents.save(new LegalDocument(LegalDocumentType.PRIVACY_POLICY,
				"0." + ThreadLocalRandom.current().nextInt(100_000), "Política vieja", "https://example.com/legal/vieja",
				Instant.parse("2025-01-01T00:00:00Z")))
			.getId());

		assertThat(accept("[%d]".formatted(old))).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("policy_not_current"));
		assertThat(accept("[]")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void theProfileChangesOnlyWithTheCurrentVersion() {
		String before = etag();

		assertThat(patch("{\"phone\": \"300 123 4567\"}", null)).hasStatus(HttpStatus.PRECONDITION_REQUIRED);
		assertThat(patch("{\"phone\": \"300 123 4567\"}", "\"otra\"")).hasStatus(HttpStatus.PRECONDITION_FAILED);

		MvcTestResult changed = patch("""
				{"firstName": " Ana ", "phone": "300 123 4567", "documentType": "cc", "documentNumber": "1020304050"}
				""", before);
		assertThat(changed).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.firstName", value -> value.assertThat().isEqualTo("Ana"))
			.hasPathSatisfying("$.lastName", value -> value.assertThat().isEqualTo("Pérez"))
			.hasPathSatisfying("$.documentType", value -> value.assertThat().isEqualTo("CC"))
			.hasPathSatisfying("$.phone", value -> value.assertThat().isEqualTo("300 123 4567"));
		String after = changed.getResponse().getHeader(HttpHeaders.ETAG);
		assertThat(after).isNotEqualTo(before).isEqualTo(etag());

		assertThat(patch("{\"phone\": \"\", \"documentType\": \"\", \"documentNumber\": \"\"}", after))
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.phone", value -> value.assertThat().isNull())
			.hasPathSatisfying("$.documentNumber", value -> value.assertThat().isNull());
	}

	@Test
	void badProfilesAreRejected() {
		String tag = etag();

		assertThat(patch("{\"firstName\": \"  \"}", tag)).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.errors[0].field", value -> value.assertThat().isEqualTo("firstName"));
		assertThat(patch("{\"documentType\": \"CC\"}", tag)).bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("document_incomplete"));
		assertThat(patch("{\"documentType\": \"CC\", \"documentNumber\": \"12AB\"}", tag)).bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_document"));

		String nit = "9" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999) + "-7";
		assertThat(patch("{\"documentType\": \"NIT\", \"documentNumber\": \"%s\"}".formatted(nit), tag))
			.hasStatus(HttpStatus.OK);
		userId = createUser();
		token = accessTokens.issue(userId, UUID.randomUUID(), List.of("customer"), clock.instant());
		assertThat(patch("{\"documentType\": \"NIT\", \"documentNumber\": \"%s\"}".formatted(nit), etag()))
			.hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("document_in_use"));
	}

}
