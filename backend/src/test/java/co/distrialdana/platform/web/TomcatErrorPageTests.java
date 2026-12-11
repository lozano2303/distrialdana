package co.distrialdana.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;

/**
 * Hallazgo F-08 de las pruebas de ruptura: Tomcat rechaza un %2F en la ruta antes de llegar a Spring, y respondía con
 * su página de error en HTML. Ahora responde Problem Details, como el resto de la API.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "spring.flyway.enabled=true")
class TomcatErrorPageTests {

	@LocalServerPort
	private int port;

	@Test
	void anEncodedSlashGetsProblemDetailsInsteadOfTomcatHtml() throws Exception {
		HttpResponse<String> response = HttpClient.newHttpClient()
			.send(HttpRequest
				.newBuilder(URI.create("http://localhost:" + port
						+ "/api/v1/catalog/product-pages/..%2F..%2Fetc%2Fpasswd"))
				.build(), HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
				type -> assertThat(type).startsWith("application/problem+json"));
		assertThat(response.body()).doesNotContainIgnoringCase("<html")
			.doesNotContainIgnoringCase("tomcat")
			.contains("\"status\":400");
	}

}
