package co.distrialdana.security.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.LegalDocumentRepository;
import co.distrialdana.security.service.AccountEmailSender;
import co.distrialdana.security.service.GoogleIdTokens;
import co.distrialdana.security.service.GoogleIdentity;

/** POST /auth/google con el token de Google simulado. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class GoogleLoginControllerTests {

	private static final String ID_TOKEN = "token-de-google-simulado";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private LegalDocumentRepository documents;

	@MockitoBean
	private GoogleIdTokens googleTokens;

	@MockitoBean
	private AccountEmailSender emails;

	private String documentIdsJson;

	@BeforeEach
	void setUp() {
		documentIdsJson = SecurityTestSupport.currentDocuments(documents)
			.stream()
			.map(String::valueOf)
			.collect(Collectors.joining(",", "[", "]"));
		String email = "web-google-" + UUID.randomUUID() + "@example.com";
		when(googleTokens.verify(ID_TOKEN))
			.thenReturn(new GoogleIdentity("google-" + UUID.randomUUID(), email, "Laura", "Pérez"));
	}

	private MvcTestResult post(String json, String clientType) {
		var request = mvc.post()
			.uri("/api/v1/security/auth/google")
			.with(r -> {
				r.setRemoteAddr("198.51.100." + (1 + (int) (Math.random() * 250)));
				return r;
			})
			.header("X-Requested-With", "XMLHttpRequest")
			.contentType(MediaType.APPLICATION_JSON)
			.content(json);
		if (clientType != null) {
			request = request.header("X-Client-Type", clientType);
		}
		return request.exchange();
	}

	@Test
	void theFirstTimeAsksForThePolicyAndThenStartsTheSession() {
		assertThat(post("{\"idToken\": \"%s\"}".formatted(ID_TOKEN), null)).hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("policy_acceptance_required"));

		MvcTestResult started = post("""
				{"idToken": "%s", "acceptedDocumentIds": %s}
				""".formatted(ID_TOKEN, documentIdsJson), null);

		assertThat(started).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.accessToken", value -> value.assertThat().asString().isNotBlank());
		assertThat(started.getResponse().getHeader(HttpHeaders.SET_COOKIE)).startsWith("refresh_token=")
			.contains("HttpOnly");
	}

	@Test
	void theFieldAppGetsTheRefreshTokenInTheBody() {
		post("{\"idToken\": \"%s\", \"acceptedDocumentIds\": %s}".formatted(ID_TOKEN, documentIdsJson), null);

		assertThat(post("{\"idToken\": \"%s\"}".formatted(ID_TOKEN), "field-app")).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.refreshToken", value -> value.assertThat().asString().isNotBlank());
	}

	@Test
	void theTokenIsRequiredAndSoIsTheHeader() {
		assertThat(post("{}", null)).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("validation_failed"));
		assertThat(mvc.post()
			.uri("/api/v1/security/auth/google")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"idToken\": \"%s\"}".formatted(ID_TOKEN))
			.exchange()).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("requested_with_required"));
	}

}
