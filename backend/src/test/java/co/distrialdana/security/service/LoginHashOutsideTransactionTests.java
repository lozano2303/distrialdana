package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.SecurityTestSupport;

/**
 * Hallazgo F-01 de las pruebas de ruptura: Argon2 se calculaba con la transacción abierta, y cada login en cola tenía
 * una de las 10 conexiones de la base. Ahora el hash va entre dos transacciones cortas, sin conexión tomada.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class LoginHashOutsideTransactionTests {

	@Autowired
	private SessionService sessions;

	@Autowired
	private JdbcTemplate jdbc;

	@MockitoSpyBean
	private PasswordEncoder passwordEncoder;

	@MockitoBean
	private AccountEmailSender emails;

	@Test
	void theLoginHashesWithoutATransactionAndStillRecordsTheAttempt() {
		List<Boolean> inTransaction = new ArrayList<>();
		doAnswer(invocation -> {
			inTransaction.add(TransactionSynchronizationManager.isActualTransactionActive());
			return invocation.callRealMethod();
		}).when(passwordEncoder).matches(anyString(), anyString());

		String email = "nadie-" + UUID.randomUUID() + "@example.com";
		assertThatThrownBy(() -> sessions.login(email, "una frase larga de prueba",
				new RequestOrigin(SecurityTestSupport.randomIpv6(), "Prueba")))
			.isInstanceOfSatisfying(ApiException.class,
					failure -> assertThat(failure.getCode()).isEqualTo("invalid_credentials"));

		assertThat(inTransaction).containsExactly(false);
		// El intento fallido igual queda guardado, aunque la respuesta sea un error
		assertThat(jdbc.queryForObject(
				"select count(*) from security.login_attempt where email_attempted = ? and failure_reason = 'unknown_email'",
				Integer.class, email))
			.isEqualTo(1);
	}

}
