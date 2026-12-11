package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LegalDocumentRepository;

/**
 * Hallazgo S-02: las rutas sin sesión responden lo mismo exista o no la cuenta, pero solo calculaban Argon2 en uno de
 * los dos casos, y el tiempo de respuesta delataba qué correos están registrados. Argon2 es casi todo el tiempo de la
 * petición, así que se compara cuántas veces se calcula y no los milisegundos, que cambian de un equipo a otro.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class SameWorkWithoutAccountTests {

	private static final String PASSWORD = "una frase larga de prueba";

	private static final String NEW_PASSWORD = "otra frase larga de prueba";

	@Autowired
	private RegistrationService registration;

	@Autowired
	private PasswordResetService reset;

	@Autowired
	private AccountChangeService changes;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private LegalDocumentRepository documents;

	@Autowired
	private MutableClock clock;

	@MockitoSpyBean
	private PasswordEncoder passwordEncoder;

	@MockitoBean
	private AccountEmailSender emails;

	private Set<Long> documentIds;

	private RequestOrigin origin;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		documentIds = SecurityTestSupport.currentDocuments(documents);
		origin = new RequestOrigin(SecurityTestSupport.randomIpv6(), "Prueba");
	}

	private static String newEmail() {
		return "persona-" + UUID.randomUUID() + "@example.com";
	}

	private void register(String email) {
		registration.register(new RegisterCommand(email, PASSWORD, "Laura", "Pérez", documentIds), origin);
	}

	private String pendingAccount() {
		String email = newEmail();
		register(email);
		return email;
	}

	private String activeAccount() {
		String email = pendingAccount();
		ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
		verify(emails).sendActivationCode(eq(email), any(), code.capture());
		registration.activate(email, code.getValue());
		return email;
	}

	/** Cuántas veces se calculó Argon2 en la acción: al crear un hash y al comparar contra uno. */
	private List<String> hashesOf(Runnable action) {
		clearInvocations(passwordEncoder);
		try {
			action.run();
		}
		catch (ApiException ex) {
			assertThat(ex.getCode()).isEqualTo("invalid_code");
		}
		return mockingDetails(passwordEncoder).getInvocations()
			.stream()
			.map(invocation -> invocation.getMethod().getName())
			.filter(name -> name.equals("encode") || name.equals("matches"))
			.sorted()
			.toList();
	}

	@Test
	void registeringAnEmailThatAlreadyExistsCostsTheSame() {
		String existing = pendingAccount();

		List<String> withoutAccount = hashesOf(() -> register(newEmail()));

		assertThat(withoutAccount).isNotEmpty();
		assertThat(hashesOf(() -> register(existing))).isEqualTo(withoutAccount);
	}

	@Test
	void resendingTheActivationCodeCostsTheSame() {
		String pending = pendingAccount();

		List<String> withAccount = hashesOf(() -> registration.resendActivationCode(pending, origin));

		assertThat(withAccount).isNotEmpty();
		assertThat(hashesOf(() -> registration.resendActivationCode(newEmail(), origin))).isEqualTo(withAccount);
	}

	@Test
	void askingForAPasswordResetCostsTheSame() {
		String active = activeAccount();

		List<String> withAccount = hashesOf(() -> reset.requestReset(active, origin));

		assertThat(withAccount).isNotEmpty();
		assertThat(hashesOf(() -> reset.requestReset(newEmail(), origin))).isEqualTo(withAccount);
	}

	@Test
	void activatingWithAWrongCodeCostsTheSame() {
		String pending = pendingAccount();

		List<String> withAccount = hashesOf(() -> registration.activate(pending, "no-es"));

		assertThat(withAccount).isNotEmpty();
		assertThat(hashesOf(() -> registration.activate(newEmail(), "no-es"))).isEqualTo(withAccount);
	}

	@Test
	void confirmingAResetWithAWrongCodeCostsTheSame() {
		String withCode = activeAccount();
		reset.requestReset(withCode, origin);
		String withoutCode = activeAccount();

		List<String> withAccount = hashesOf(() -> reset.confirmReset(withCode, "no-es", NEW_PASSWORD));

		assertThat(withAccount).isNotEmpty();
		assertThat(hashesOf(() -> reset.confirmReset(withoutCode, "no-es", NEW_PASSWORD))).isEqualTo(withAccount);
		assertThat(hashesOf(() -> reset.confirmReset(newEmail(), "no-es", NEW_PASSWORD))).isEqualTo(withAccount);
	}

	@Test
	void askingToChangeToAnEmailThatAlreadyExistsCostsTheSame() {
		String taken = pendingAccount();
		UUID userId = users.findByEmail(activeAccount()).orElseThrow().getId();

		List<String> freeEmail = hashesOf(() -> changes.requestEmailChange(userId, newEmail(), PASSWORD, origin));

		assertThat(freeEmail).isNotEmpty();
		assertThat(hashesOf(() -> changes.requestEmailChange(userId, taken, PASSWORD, origin))).isEqualTo(freeEmail);
	}

}
