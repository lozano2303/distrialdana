package co.distrialdana.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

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

import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;

/**
 * Hallazgo F-01 de las pruebas de ruptura: logins desde muchas IPs tomaban todas las conexiones de la base mientras
 * calculaban Argon2, y se caía también el catálogo. Ahora hay un tope de peticiones de autenticación a la vez; las
 * que sobran reciben 503 enseguida, sin tocar la base.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = { "spring.flyway.enabled=true", "spring.datasource.hikari.maximum-pool-size=3",
		"distrialdana.auth-bulkhead.max-concurrent=1", "distrialdana.auth-bulkhead.max-wait=100ms" })
@AutoConfigureMockMvc
class AuthBulkheadTests {

	// Contraseña inventada, solo para estas pruebas
	private static final String PASSWORD = "una frase larga de prueba";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private AuthBulkhead bulkhead;

	private static String randomIp() {
		ThreadLocalRandom random = ThreadLocalRandom.current();
		return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
	}

	private MvcTestResult login() {
		return mvc.post()
			.uri("/api/v1/security/auth/login")
			.header("X-Requested-With", "XMLHttpRequest")
			.with(request -> {
				request.setRemoteAddr(randomIp());
				return request;
			})
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email": "nadie-%s@example.com", "password": "%s"}
					""".formatted(UUID.randomUUID(), PASSWORD))
			.exchange();
	}

	@Test
	void whenTheBulkheadIsFullALoginGets503AtOnce() throws InterruptedException {
		assertThat(bulkhead.tryEnter()).isTrue();
		try {
			long start = System.nanoTime();
			MvcTestResult busy = login();
			assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
			assertThat(busy).hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
				.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
				.bodyJson()
				.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("service_busy"));
			assertThat(Long.parseLong(busy.getResponse().getHeader(HttpHeaders.RETRY_AFTER))).isPositive();
		}
		finally {
			bulkhead.leave();
		}

		assertThat(login()).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void theRefreshAndTheCatalogDoNotUseTheBulkhead() throws InterruptedException {
		assertThat(bulkhead.tryEnter()).isTrue();
		try {
			assertThat(mvc.get().uri("/api/v1/catalog/products")).hasStatusOk();
			assertThat(mvc.post()
				.uri("/api/v1/security/auth/refresh")
				.header("X-Requested-With", "XMLHttpRequest")
				.exchange()
				.getResponse()
				.getStatus()).isNotEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
		}
		finally {
			bulkhead.leave();
		}
	}

	@Test
	void manyLoginsAtOnceDoNotStarveTheCatalog() throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(16);
		try {
			List<Future<MvcTestResult>> logins = new ArrayList<>();
			for (int i = 0; i < 16; i++) {
				logins.add(pool.submit(this::login));
			}
			long start = System.nanoTime();
			assertThat(mvc.get().uri("/api/v1/catalog/products")).hasStatusOk();
			assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(1));
			for (Future<MvcTestResult> login : logins) {
				assertThat(login.get().getResponse().getStatus()).isIn(401, 503);
			}
		}
		finally {
			pool.shutdownNow();
		}
	}

}
