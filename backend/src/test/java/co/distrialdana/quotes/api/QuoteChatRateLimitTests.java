package co.distrialdana.quotes.api;

import static org.assertj.core.api.Assertions.assertThat;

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

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;

/** 20 mensajes del chat por minuto y por persona (12-ux-ui/quote-chat.md#reglas). Los datos son ficticios. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = { "spring.flyway.enabled=true", "distrialdana.rate-limit.enabled=true" })
@AutoConfigureMockMvc
class QuoteChatRateLimitTests {

	private static final String QUOTES = "/api/v1/quotes/quotes/";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private TestSessions testSessions;

	@Autowired
	private MutableClock clock;

	@Test
	void tooManyMessagesInAMinuteAnswer429AndTheAdvisorGoesOn() {
		UUID customer = UUID.randomUUID();
		UUID advisor = UUID.randomUUID();
		UUID quote = takenQuote(customer, advisor);
		String customerToken = token(customer, "customer");

		for (int i = 0; i < 20; i++) {
			assertThat(say(customerToken, quote, "Mensaje " + i)).hasStatus(HttpStatus.CREATED);
		}
		MvcTestResult tooMany = say(customerToken, quote, "Uno más");
		assertThat(tooMany).hasStatus(HttpStatus.TOO_MANY_REQUESTS).containsHeader(HttpHeaders.RETRY_AFTER);
		assertThat(tooMany).bodyJson().extractingPath("$.detail")
			.isEqualTo("Estás enviando muchos mensajes. Espera un momento.");
		// Leer no cuenta, y cada persona tiene su límite
		assertThat(mvc.get().uri(QUOTES + quote + "/messages").header(HttpHeaders.AUTHORIZATION, customerToken))
			.hasStatusOk();
		assertThat(say(token(advisor, "sales_advisor"), quote, "Aquí estoy")).hasStatus(HttpStatus.CREATED);
	}

	/**
	 * Una cotización tomada, sin productos. Los plazos quedan muy lejos para que el worker de otras pruebas no la
	 * toque.
	 */
	private UUID takenQuote(UUID customer, UUID advisor) {
		int agency = jdbc.queryForObject("""
				insert into locations.agency (name, municipality_id)
				values (?, (select min(municipality_id) from locations.municipality)) returning agency_id""", Integer.class,
				"Agencia Ficticia " + UUID.randomUUID());
		UUID branch = jdbc.queryForObject("""
				insert into customers.customer (erp_code, business_name, agency_id) values (?, 'Tienda de Ejemplo', ?)
				returning customer_id""", UUID.class, "C-" + UUID.randomUUID().toString().substring(0, 8), agency);
		return jdbc.queryForObject("""
				insert into quotes.quote (quote_number, quote_status_id, customer_id, requested_by, agency_id, advisor_id,
				  taken_at, next_reminder_at, review_expires_at)
				values ('COT-2099-' || lpad(cast(nextval('quotes.quote_number_2026_seq') as varchar), 6, '0'),
				  (select quote_status_id from quotes.quote_status where code = 'in_review'), ?, ?, ?, ?, now(),
				  '2100-01-01', '2100-01-01')
				returning quote_id""", UUID.class, branch, customer, agency, advisor);
	}

	private MvcTestResult say(String token, UUID quote, String text) {
		return mvc.post()
			.uri(QUOTES + quote + "/messages")
			.header(HttpHeaders.AUTHORIZATION, token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"body\": \"" + text + "\"}")
			.exchange();
	}

	private String token(UUID userId, String role) {
		return "Bearer " + testSessions.issue(userId, List.of(role), clock.instant());
	}

}
