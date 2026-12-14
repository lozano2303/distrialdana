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
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;

/** 60 cambios del carrito por minuto y por cuenta (12-ux-ui/cart.md). */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = { "spring.flyway.enabled=true", "distrialdana.rate-limit.enabled=true" })
@AutoConfigureMockMvc
class CartRateLimitTests {

	private static final String CART = "/api/v1/quotes/carts/me";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private TestSessions testSessions;

	@Autowired
	private MutableClock clock;

	@Test
	void tooManyChangesInAMinuteAnswer429AndOtherAccountsGoOn() {
		String token = token();
		for (int i = 0; i < 60; i++) {
			assertThat(clear(token, i)).hasStatusOk();
		}
		assertThat(clear(token, 60)).hasStatus(HttpStatus.TOO_MANY_REQUESTS).containsHeader(HttpHeaders.RETRY_AFTER);
		// Mirarlo no cuenta, y cada cuenta tiene su límite
		assertThat(mvc.get().uri(CART).header(HttpHeaders.AUTHORIZATION, token)).hasStatusOk();
		assertThat(clear(token(), 0)).hasStatusOk();
	}

	private MvcTestResult clear(String token, int version) {
		return mvc.delete()
			.uri(CART + "/items")
			.header(HttpHeaders.AUTHORIZATION, token)
			.header(HttpHeaders.IF_MATCH, "\"" + version + "\"")
			.exchange();
	}

	private String token() {
		return "Bearer " + testSessions.issue(UUID.randomUUID(), List.of("customer"), clock.instant());
	}

}
