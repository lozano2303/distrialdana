package co.distrialdana.customers.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

/**
 * Límite de envíos del registro del negocio por cuenta (07-api/guidelines.md, Límites). Va aparte porque las demás
 * pruebas corren con el limitador apagado; el contexto propio evita compartir contadores con otras pruebas.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = { "spring.flyway.enabled=true", "distrialdana.rate-limit.enabled=true",
		"distrialdana.test.context=customers-rate-limit" })
@AutoConfigureMockMvc
class BusinessRegistrationRateLimitTests {

	private static final String MINE = "/api/v1/customers/me/business-registration";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private TestSessions testSessions;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	@Test
	void anAccountCannotSendTooManyRequests() {
		clock.set(Instant.now());
		UUID userId = tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(),
				UserType.CUSTOMER, "limite-" + UUID.randomUUID() + "@example.com")).getId());
		String token = "Bearer " + testSessions.issue(userId, List.of("customer"), clock.instant());
		int neiva = jdbc.queryForObject("select municipality_id from locations.municipality where dane_code = '41001'",
				Integer.class);
		assertThat(mvc.post()
			.uri(MINE)
			.header(HttpHeaders.AUTHORIZATION, token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"documentType": "NIT", "taxId": "900777888-9", "legalName": "Comercializadora de Ejemplo",
					 "businessName": "Tienda de Ejemplo", "phone": "3000000000", "email": "tienda@example.com",
					 "branches": [{"address": "Calle 1 # 2-3", "municipalityId": %d}]}""".formatted(neiva))
			.exchange()).hasStatus(HttpStatus.CREATED);

		// El envío y 9 verificaciones rápidas caben en la hora; la siguiente no
		MvcTestResult last = null;
		for (int i = 0; i < 10; i++) {
			last = mvc.post().uri(MINE + "/quick-review").header(HttpHeaders.AUTHORIZATION, token).exchange();
		}
		assertThat(last).hasStatus(HttpStatus.TOO_MANY_REQUESTS).containsHeader(HttpHeaders.RETRY_AFTER);
	}

	/** Los cambios del negocio aprobado tienen su propio límite: 10 por cuenta cada hora. */
	@Test
	void anAccountCannotChangeTheContactTooManyTimes() {
		clock.set(Instant.now());
		UUID userId = tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(),
				UserType.CUSTOMER, "limite-" + UUID.randomUUID() + "@example.com")).getId());
		String token = "Bearer " + testSessions.issue(userId, List.of("customer"), clock.instant());
		jdbc.update("""
				insert into customers.business_registration (app_user_id, document_type, tax_id, legal_name, business_name,
				  phone, email, status, reviewed_by, reviewed_at)
				values (?, 'NIT', '900777999-1', 'Comercializadora de Ejemplo', 'Tienda de Ejemplo', '3000000000',
				  'tienda@example.com', 'approved', ?, now())""", userId, userId);

		for (int i = 0; i <= 10; i++) {
			MvcTestResult result = mvc.put()
				.uri(MINE + "/contact")
				.header(HttpHeaders.AUTHORIZATION, token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"phone\": \"31000000%02d\", \"email\": \"tienda@example.com\"}".formatted(i))
				.exchange();
			assertThat(result).hasStatus(i < 10 ? HttpStatus.OK : HttpStatus.TOO_MANY_REQUESTS);
		}
	}

}
