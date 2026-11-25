package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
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
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.PolicyAccepted;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.UserRegistered;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LegalDocumentRepository;
import co.distrialdana.security.persistence.LoginCredentialsRepository;
import co.distrialdana.security.persistence.UserType;
import co.distrialdana.security.persistence.VerificationCode;
import co.distrialdana.security.persistence.VerificationCodeRepository;
import co.distrialdana.security.persistence.VerificationPurpose;

@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@RecordApplicationEvents
class RegistrationServiceTests {

	private static final RequestOrigin ORIGIN = new RequestOrigin(InetAddress.ofLiteral("192.0.2.20"), "Prueba");

	private static final String PASSWORD = "una frase larga de prueba";

	@Autowired
	private RegistrationService registration;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private LoginCredentialsRepository credentials;

	@Autowired
	private VerificationCodeRepository codes;

	@Autowired
	private LegalDocumentRepository documents;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private MutableClock clock;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private ApplicationEvents events;

	@MockitoBean
	private AccountEmailSender emails;

	private Set<Long> documentIds;

	private String email;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		documentIds = SecurityTestSupport.currentDocuments(documents);
		email = "persona-" + UUID.randomUUID() + "@example.com";
	}

	private RegisterCommand command(String address, Set<Long> accepted) {
		return new RegisterCommand(address, PASSWORD, "Laura", "Pérez", accepted);
	}

	/** Registra y devuelve el código que habría llegado por correo. */
	private String registerAndCaptureCode() {
		registration.register(command(email, documentIds), ORIGIN);
		ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
		verify(emails).sendActivationCode(eq(email), eq("Laura"), code.capture());
		return code.getValue();
	}

	private String statusOf(String address) {
		return tx.execute(status -> users.findByEmail(address).orElseThrow().getStatus().getCode());
	}

	private VerificationCode latestCode(String address) {
		return tx.execute(status -> {
			AppUser user = users.findByEmail(address).orElseThrow();
			return codes.findFirstByAppUserAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(user,
					VerificationPurpose.ACCOUNT_ACTIVATION).orElse(null);
		});
	}

	@Test
	void registeringCreatesAPendingCustomerAndSendsACode() {
		String code = registerAndCaptureCode();

		assertThat(code).matches("\\d{6}");
		assertThat(statusOf(email)).isEqualTo("pending_activation");
		tx.executeWithoutResult(status -> {
			AppUser user = users.findByEmail(email).orElseThrow();
			assertThat(user.getUserType()).isEqualTo(UserType.CUSTOMER);
			assertThat(user.getEmailVerifiedAt()).isNull();
			String hash = credentials.findById(user.getId()).orElseThrow().getPasswordHash();
			assertThat(hash).startsWith("{argon2}$argon2id$v=19$m=19456,t=2,p=1$");
			assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
		});
		VerificationCode stored = latestCode(email);
		assertThat(stored.getCodeHash()).isNotEqualTo(code).startsWith("{argon2}");
		assertThat(stored.getExpiresAt())
			.isEqualTo(clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS).plus(Duration.ofMinutes(15)));
		assertThat(events.stream(UserRegistered.class).toList()).hasSize(1);
		assertThat(events.stream(PolicyAccepted.class).findFirst().orElseThrow().legalDocumentIds())
			.containsExactlyInAnyOrderElementsOf(documentIds);
	}

	@Test
	void withoutAcceptingEveryCurrentDocumentNothingIsSaved() {
		Set<Long> missingOne = new HashSet<>(documentIds);
		missingOne.remove(missingOne.iterator().next());

		assertThatThrownBy(() -> registration.register(command(email, missingOne), ORIGIN))
			.isInstanceOfSatisfying(ApiException.class,
					ex -> assertThat(ex.getCode()).isEqualTo("policy_acceptance_required"));
		assertThat(users.findByEmail(email)).isEmpty();
		verify(emails, never()).sendActivationCode(anyString(), anyString(), anyString());
	}

	@Test
	void anExistingEmailGetsANoticeAndTheSameAnswer() {
		registerAndCaptureCode();

		registration.register(command(email.toUpperCase(), documentIds), ORIGIN);

		verify(emails).sendAlreadyRegistered(email.toUpperCase());
		Long accounts = tx.execute(
				status -> users.findAll().stream().filter(u -> u.getEmail().equalsIgnoreCase(email)).count());
		assertThat(accounts).isEqualTo(1L);
	}

	@Test
	void theRightCodeActivatesTheAccount() {
		String code = registerAndCaptureCode();

		registration.activate(email, code);

		assertThat(statusOf(email)).isEqualTo("active");
		Instant verifiedAt = tx.execute(status -> users.findByEmail(email).orElseThrow().getEmailVerifiedAt());
		assertThat(verifiedAt).isNotNull();
		assertThat(latestCode(email)).isNull();
		assertThatThrownBy(() -> registration.activate(email, code)).isInstanceOf(ApiException.class);
	}

	@Test
	void aWrongCodeCountsAsAnAttemptAndFiveKillTheCode() {
		String code = registerAndCaptureCode();
		String wrong = code.equals("000000") ? "111111" : "000000";

		for (int i = 0; i < VerificationCode.MAX_ATTEMPTS; i++) {
			assertThatThrownBy(() -> registration.activate(email, wrong))
				.isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("invalid_code"));
		}

		assertThat(latestCode(email).getAttempts()).isEqualTo((short) VerificationCode.MAX_ATTEMPTS);
		assertThatThrownBy(() -> registration.activate(email, code)).isInstanceOf(ApiException.class);
		assertThat(statusOf(email)).isEqualTo("pending_activation");
	}

	@Test
	void anExpiredCodeDoesNotWork() {
		String code = registerAndCaptureCode();
		clock.advance(Duration.ofMinutes(15));

		assertThatThrownBy(() -> registration.activate(email, code)).isInstanceOf(ApiException.class);
		assertThat(statusOf(email)).isEqualTo("pending_activation");
	}

	@Test
	void anUnknownEmailGetsTheSameError() {
		assertThatThrownBy(() -> registration.activate(email, "123456"))
			.isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("invalid_code"));
	}

	@Test
	void resendingInvalidatesThePreviousCode() {
		String first = registerAndCaptureCode();

		registration.resendActivationCode(email, ORIGIN);

		ArgumentCaptor<String> codesSent = ArgumentCaptor.forClass(String.class);
		verify(emails, org.mockito.Mockito.times(2)).sendActivationCode(eq(email), eq("Laura"), codesSent.capture());
		List<String> sent = codesSent.getAllValues();
		String second = sent.get(1);
		if (!first.equals(second)) {
			assertThatThrownBy(() -> registration.activate(email, first)).isInstanceOf(ApiException.class);
		}
		registration.activate(email, second);
		assertThat(statusOf(email)).isEqualTo("active");
	}

	@Test
	void resendingToAnUnknownOrActiveAccountSendsNothing() {
		registration.resendActivationCode(email, ORIGIN);
		verify(emails, never()).sendActivationCode(anyString(), anyString(), anyString());

		String code = registerAndCaptureCode();
		registration.activate(email, code);
		registration.resendActivationCode(email, ORIGIN);
		verify(emails, org.mockito.Mockito.times(1)).sendActivationCode(anyString(), anyString(), anyString());
	}

	@Test
	void withNoCurrentDocumentsNobodyCanRegister() {
		clock.set(SecurityTestSupport.EFFECTIVE_FROM.minus(Duration.ofDays(1)));

		assertThatThrownBy(() -> registration.register(command(email, documentIds), ORIGIN))
			.isInstanceOfSatisfying(ApiException.class,
					ex -> assertThat(ex.getCode()).isEqualTo("policy_acceptance_required"));
	}

}
