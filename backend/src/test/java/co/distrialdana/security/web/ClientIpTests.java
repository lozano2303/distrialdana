package co.distrialdana.security.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.LegalDocumentRepository;
import co.distrialdana.security.service.AccountEmailSender;

/**
 * De dónde sale la IP detrás de Caddy (07-api/guidelines.md, "De dónde sale la IP"). Con un servidor de verdad:
 * MockMvc no pasa por Tomcat, que es quien lee {@code X-Forwarded-For}.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.flyway.enabled=true", "distrialdana.rate-limit.enabled=true" })
class ClientIpTests {

	// Contraseña inventada, solo para estas pruebas
	private static final String PASSWORD = "una frase larga de prueba";

	private static final HttpClient HTTP = HttpClient.newHttpClient();

	@LocalServerPort
	private int port;

	@Autowired
	private LegalDocumentRepository documents;

	@MockitoBean
	private AccountEmailSender emails;

	/** Una IP pública de documentación (RFC 5737), distinta en cada prueba. */
	private static String randomClientIp() {
		ThreadLocalRandom random = ThreadLocalRandom.current();
		return "203.0." + random.nextInt(256) + "." + random.nextInt(1, 255);
	}

	/** Registra una cuenta pasando por la API como lo haría Caddy: la petición sale de 127.0.0.1. */
	private int register(String forwardedFor) throws IOException, InterruptedException {
		String ids = SecurityTestSupport.currentDocuments(documents)
			.stream()
			.map(String::valueOf)
			.collect(Collectors.joining(",", "[", "]"));
		String body = """
				{"email": "ip-%s@example.com", "password": "%s", "firstName": "Laura", "lastName": "Pérez",
				 "acceptedDocumentIds": %s}
				""".formatted(UUID.randomUUID(), PASSWORD, ids);
		HttpRequest request = HttpRequest
			.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/security/auth/register"))
			.header("Content-Type", "application/json")
			.header("X-Forwarded-For", forwardedFor)
			.POST(HttpRequest.BodyPublishers.ofString(body))
			.build();
		return HTTP.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
	}

	@Test
	void behindTheProxyEachVisitorHasItsOwnLimit() throws Exception {
		String first = randomClientIp();
		for (int i = 0; i < AuthController.REGISTER_PER_IP.capacity(); i++) {
			assertThat(register(first)).isEqualTo(202);
		}
		assertThat(register(first)).isEqualTo(429);

		// Otro visitante detrás del mismo Caddy no paga por el primero
		assertThat(register(randomClientIp())).isEqualTo(202);
	}

	/** Si quien llama no es un proxy de confianza, su X-Forwarded-For no cuenta: no puede inventarse otra IP. */
	@Nested
	@TestPropertySource(properties = "server.tomcat.remoteip.internal-proxies=10\\.255\\.255\\.254")
	class FromAnUntrustedAddress {

		@Test
		void aForgedForwardedForIsIgnored() throws Exception {
			for (int i = 0; i < AuthController.REGISTER_PER_IP.capacity(); i++) {
				assertThat(register(randomClientIp())).isEqualTo(202);
			}
			assertThat(register(randomClientIp())).isEqualTo(429);
		}

	}

}
