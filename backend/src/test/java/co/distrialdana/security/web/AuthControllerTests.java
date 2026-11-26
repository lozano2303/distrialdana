package co.distrialdana.security.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.LegalDocumentRepository;
import co.distrialdana.security.service.AccountEmailSender;

/** Las rutas públicas de registro, con el formato de errores del contrato (Problem Details y code). */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class AuthControllerTests {

	private static final String BASE = "/api/v1/security/auth";

	// Contraseñas inventadas, solo para estas pruebas. Van en constantes y el JSON se arma con %s
	private static final String PASSWORD = "una frase larga de prueba";

	private static final String NEW_PASSWORD = "otra frase larga distinta";

	private static final String SHORT_PASSWORD = "corta12345";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private LegalDocumentRepository documents;

	@MockitoBean
	private AccountEmailSender emails;

	private String documentIdsJson;

	private String email;

	@BeforeEach
	void setUp() {
		Set<Long> ids = SecurityTestSupport.currentDocuments(documents);
		documentIdsJson = ids.stream().map(String::valueOf).collect(Collectors.joining(",", "[", "]"));
		email = "web-" + UUID.randomUUID() + "@example.com";
	}

	private MvcTestResult post(String path, String json) {
		return mvc.post().uri(BASE + path).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

	private String confirmBody(String code, String newPassword) {
		return "{\"email\": \"%s\", \"code\": \"%s\", \"newPassword\": \"%s\"}".formatted(email, code, newPassword);
	}

	private String registerBody(String password) {
		return """
				{"email": "%s", "password": "%s", "firstName": " Laura ", "lastName": "Pérez",
				 "acceptedDocumentIds": %s}
				""".formatted(email, password, documentIdsJson);
	}

	@Test
	void registerAndActivateThroughTheApi() {
		assertThat(post("/register", registerBody(PASSWORD))).hasStatus(HttpStatus.ACCEPTED);
		ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
		verify(emails).sendActivationCode(eq(email), eq("Laura"), code.capture());

		assertThat(post("/activate", """
				{"email": "%s", "code": "%s"}
				""".formatted(email, code.getValue()))).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void aShortPasswordIsAValidationError() {
		MvcTestResult result = post("/register", registerBody(SHORT_PASSWORD));

		assertThat(result).hasStatus(HttpStatus.BAD_REQUEST)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("validation_failed"))
			.hasPathSatisfying("$.errors[0].field", value -> value.assertThat().isEqualTo("password"));
		verify(emails, never()).sendActivationCode(anyString(), anyString(), anyString());
	}

	@Test
	void aWrongCodeIsAProblemWithItsCode() {
		MvcTestResult result = post("/activate", """
				{"email": "%s", "code": "123456"}
				""".formatted(email));

		assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_code"))
			.hasPathSatisfying("$.title", value -> value.assertThat().isEqualTo("El código no sirve"));
	}

	@Test
	void resendAlwaysAnswersTheSame() {
		assertThat(post("/codes/resend", """
				{"email": "%s", "purpose": "account_activation"}
				""".formatted(email))).hasStatus(HttpStatus.ACCEPTED);
		assertThat(post("/codes/resend", """
				{"email": "%s", "purpose": "password_reset"}
				""".formatted(email))).hasStatus(HttpStatus.ACCEPTED);
		verify(emails, never()).sendActivationCode(anyString(), anyString(), anyString());
	}

	@Test
	void resetThePasswordThroughTheApi() {
		post("/register", registerBody(PASSWORD));
		ArgumentCaptor<String> activation = ArgumentCaptor.forClass(String.class);
		verify(emails).sendActivationCode(eq(email), eq("Laura"), activation.capture());
		post("/activate", "{\"email\": \"%s\", \"code\": \"%s\"}".formatted(email, activation.getValue()));

		assertThat(post("/password-reset", "{\"email\": \"%s\"}".formatted(email))).hasStatus(HttpStatus.ACCEPTED);
		assertThat(post("/password-reset", "{\"email\": \"nadie-%s\"}".formatted(email)))
			.hasStatus(HttpStatus.ACCEPTED);
		ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
		verify(emails).sendPasswordResetCode(eq(email), eq("Laura"), code.capture());

		assertThat(post("/password-reset/confirm", confirmBody(code.getValue(), SHORT_PASSWORD)))
			.hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.errors[0].field", value -> value.assertThat().isEqualTo("newPassword"));
		assertThat(post("/password-reset/confirm", confirmBody(code.getValue(), PASSWORD)))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("password_recently_used"));
		assertThat(post("/password-reset/confirm", confirmBody(code.getValue(), NEW_PASSWORD)))
			.hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void springErrorsAlsoCarryACodeAndASpanishTitle() {
		assertThat(post("/register", "{ esto no es json")).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("malformed_request"))
			.hasPathSatisfying("$.title", value -> value.assertThat().isEqualTo("La petición está mal formada"));
		assertThat(mvc.post().uri(BASE + "/register").contentType(MediaType.TEXT_PLAIN).content("hola").exchange())
			.hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("unsupported_media_type"));
	}

	@Test
	void everythingElseNeedsASession() {
		assertThat(mvc.get().uri("/api/v1/security/me").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(mvc.get().uri("/actuator/health").exchange()).hasStatus(HttpStatus.OK);
	}

}
