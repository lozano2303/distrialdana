package co.distrialdana.security.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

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
import co.distrialdana.platform.RateLimit;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.LegalDocumentRepository;
import co.distrialdana.security.service.AccountEmailSender;

/** Los límites de verdad, con el limitador prendido (las demás pruebas lo apagan). */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = { "spring.flyway.enabled=true", "distrialdana.rate-limit.enabled=true" })
@AutoConfigureMockMvc
class RateLimitTests {

	// Contraseña inventada, solo para estas pruebas
	private static final String PASSWORD = "una frase larga de prueba";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private LegalDocumentRepository documents;

	@MockitoBean
	private AccountEmailSender emails;

	private static String randomIp() {
		ThreadLocalRandom random = ThreadLocalRandom.current();
		return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
	}

	private MvcTestResult post(String path, String json, String ip) {
		return mvc.post()
			.uri("/api/v1/security/auth" + path)
			.with(request -> {
				request.setRemoteAddr(ip);
				return request;
			})
			.contentType(MediaType.APPLICATION_JSON)
			.content(json)
			.exchange();
	}

	private String registerBody() {
		String ids = SecurityTestSupport.currentDocuments(documents)
			.stream()
			.map(String::valueOf)
			.collect(Collectors.joining(",", "[", "]"));
		return """
				{"email": "limite-%s@example.com", "password": "%s", "firstName": "Laura", "lastName": "Pérez",
				 "acceptedDocumentIds": %s}
				""".formatted(UUID.randomUUID(), PASSWORD, ids);
	}

	@Test
	void theSixthRegistrationFromOneIpWaits() {
		String ip = randomIp();
		for (int i = 0; i < AuthController.REGISTER_PER_IP.capacity(); i++) {
			assertThat(post("/register", registerBody(), ip)).hasStatus(HttpStatus.ACCEPTED);
		}

		MvcTestResult limited = post("/register", registerBody(), ip);
		assertThat(limited).hasStatus(HttpStatus.TOO_MANY_REQUESTS)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("too_many_requests"));
		assertThat(Long.parseLong(limited.getResponse().getHeader(HttpHeaders.RETRY_AFTER))).isPositive();
	}

	/**
	 * Hallazgo S-09: con IPv6 una sola conexión tiene todo un /64. Cambiar la dirección dentro de la red no da
	 * registros nuevos; otra red sí.
	 */
	@Test
	void registrationsCountTheWholeIpv6Network() {
		String network = "2001:db8:%x:%x::".formatted(ThreadLocalRandom.current().nextInt(0x10000),
				ThreadLocalRandom.current().nextInt(0x10000));
		for (int i = 0; i < AuthController.REGISTER_PER_IP.capacity(); i++) {
			assertThat(post("/register", registerBody(), network + Integer.toHexString(i + 1)))
				.hasStatus(HttpStatus.ACCEPTED);
		}

		assertThat(post("/register", registerBody(), network + "abcd")).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
		assertThat(post("/register", registerBody(), SecurityTestSupport.randomIpv6().getHostAddress()))
			.hasStatus(HttpStatus.ACCEPTED);
	}

	@Test
	void theWholeApiLimitCountsTheIpv6Network() {
		String network = "2001:db8:%x:%x::".formatted(ThreadLocalRandom.current().nextInt(0x10000),
				ThreadLocalRandom.current().nextInt(0x10000));
		for (int i = 0; i < RateLimit.API_PER_IP.capacity(); i++) {
			String ip = network + Integer.toHexString(i + 1);
			mvc.get().uri("/api/v1/security/legal-documents/current").with(request -> {
				request.setRemoteAddr(ip);
				return request;
			}).exchange();
		}

		assertThat(mvc.get().uri("/api/v1/security/legal-documents/current").with(request -> {
			request.setRemoteAddr(network + "ffff");
			return request;
		}).exchange()).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
	}

	@Test
	void codesAreLimitedPerEmailAcrossBothRoutes() {
		String email = "limite-" + UUID.randomUUID() + "@example.com";
		String body = "{\"email\": \"%s\", \"purpose\": \"account_activation\"}".formatted(email);

		assertThat(post("/codes/resend", body, randomIp())).hasStatus(HttpStatus.ACCEPTED);
		assertThat(post("/password-reset", "{\"email\": \"%s\"}".formatted(email), randomIp()))
			.hasStatus(HttpStatus.ACCEPTED);
		assertThat(post("/codes/resend", body, randomIp())).hasStatus(HttpStatus.ACCEPTED);

		assertThat(post("/password-reset", "{\"email\": \"%s\"}".formatted(email.toUpperCase()), randomIp()))
			.hasStatus(HttpStatus.TOO_MANY_REQUESTS);
	}

	@Test
	void theApiAsAWholeLimitsEachIp() {
		String ip = randomIp();
		for (int i = 0; i < RateLimit.API_PER_IP.capacity(); i++) {
			mvc.get().uri("/api/v1/security/legal-documents/current").with(request -> {
				request.setRemoteAddr(ip);
				return request;
			}).exchange();
		}

		assertThat(mvc.get().uri("/api/v1/security/legal-documents/current").with(request -> {
			request.setRemoteAddr(ip);
			return request;
		}).exchange()).hasStatus(HttpStatus.TOO_MANY_REQUESTS)
			.hasHeader(HttpHeaders.RETRY_AFTER, "60")
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("too_many_requests"));
		assertThat(mvc.get().uri("/actuator/health").with(request -> {
			request.setRemoteAddr(ip);
			return request;
		}).exchange()).hasStatus(HttpStatus.OK);
	}

}
