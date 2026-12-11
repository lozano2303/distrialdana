package co.distrialdana.security.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.LegalDocumentRepository;

/**
 * Hallazgo F-03 de las pruebas de ruptura: el correo con el código salía dentro de la transacción del registro. Sin
 * servidor de correo, el registro respondía 500 y se deshacía. Ahora el correo sale después del commit, aparte: el
 * registro queda guardado y, si el correo no llega, la persona pide otro código.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = { "spring.flyway.enabled=true", "spring.mail.host=127.0.0.1", "spring.mail.port=1" })
@AutoConfigureMockMvc
class RegistrationWithMailDownTests {

	// Contraseña inventada, solo para estas pruebas
	private static final String PASSWORD = "una frase larga de prueba";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private LegalDocumentRepository documents;

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void withoutAMailServerTheRegistrationIsStillSaved() {
		String email = "sin-correo-" + UUID.randomUUID() + "@example.com";
		String ids = SecurityTestSupport.currentDocuments(documents)
			.stream()
			.map(String::valueOf)
			.collect(Collectors.joining(",", "[", "]"));

		assertThat(mvc.post().uri("/api/v1/security/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
				{"email": "%s", "password": "%s", "firstName": "Laura", "lastName": "Pérez", "acceptedDocumentIds": %s}
				""".formatted(email, PASSWORD, ids))).hasStatus(HttpStatus.ACCEPTED);

		assertThat(jdbc.queryForObject("select count(*) from security.app_user where email = ?", Integer.class, email))
			.isEqualTo(1);
	}

}
