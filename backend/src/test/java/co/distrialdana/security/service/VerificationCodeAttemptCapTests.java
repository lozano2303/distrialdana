package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LoginCredentials;
import co.distrialdana.security.persistence.LoginCredentialsRepository;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;
import co.distrialdana.security.persistence.UserRole;
import co.distrialdana.security.persistence.UserRoleRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;

/**
 * El tope de 5 intentos por código no debe poder saltarse con peticiones a la vez (security-rules.md). Un código de
 * 6 dígitos solo resiste la fuerza bruta si cada intento equivocado cuenta; si varios intentos en paralelo cuentan como
 * uno, el código se vuelve adivinable. Esta prueba lanza muchos intentos equivocados al mismo tiempo contra el mismo
 * código y comprueba que el contador llega al tope y el código queda inservible.
 */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class VerificationCodeAttemptCapTests {

	private static final String PASSWORD = "la contraseña de siempre";

	private static final String NEW_PASSWORD = "una contraseña totalmente nueva";

	private static final int ATTEMPTS = 10;

	@Autowired
	private PasswordResetService reset;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private UserProfileRepository profiles;

	@Autowired
	private RoleRepository roles;

	@Autowired
	private UserRoleRepository userRoles;

	@Autowired
	private LoginCredentialsRepository credentials;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private MutableClock clock;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@MockitoBean
	private AccountEmailSender emails;

	private String email;

	private RequestOrigin origin;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		email = "fuerza-bruta-" + UUID.randomUUID() + "@example.com";
		origin = new RequestOrigin(SecurityTestSupport.randomIpv6(), "Prueba");
		tx.executeWithoutResult(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.CUSTOMER, email));
			profiles.save(new UserProfile(user, "Laura", "Pérez"));
			credentials.save(new LoginCredentials(user, passwordEncoder.encode(PASSWORD)));
			userRoles.save(new UserRole(user, roles.findByCode("customer").orElseThrow(), null));
		});
	}

	private String issuedCode() {
		reset.requestReset(email, origin);
		ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
		Mockito.verify(emails).sendPasswordResetCode(org.mockito.ArgumentMatchers.eq(email),
				org.mockito.ArgumentMatchers.eq("Laura"), captor.capture());
		return captor.getValue();
	}

	private ApiException confirmFails(String code) {
		try {
			reset.confirmReset(email, code, NEW_PASSWORD);
		}
		catch (ApiException ex) {
			return ex;
		}
		throw new AssertionError("Se esperaba invalid_code");
	}

	@Test
	void concurrentWrongAttemptsCannotBypassTheFiveTryCap() throws Exception {
		String realCode = issuedCode();
		String wrongCode = realCode.equals("000000") ? "111111" : "000000";

		CountDownLatch ready = new CountDownLatch(ATTEMPTS);
		CountDownLatch go = new CountDownLatch(1);
		List<String> outcomes = new CopyOnWriteArrayList<>();
		var pool = Executors.newFixedThreadPool(ATTEMPTS);
		for (int i = 0; i < ATTEMPTS; i++) {
			pool.submit(() -> {
				ready.countDown();
				try {
					go.await();
					reset.confirmReset(email, wrongCode, NEW_PASSWORD);
					outcomes.add("sin_error");
				}
				catch (ApiException ex) {
					outcomes.add(ex.getCode());
				}
				catch (Exception ex) {
					outcomes.add(ex.getClass().getSimpleName());
				}
			});
		}
		assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
		go.countDown();
		pool.shutdown();
		assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

		// Todos los intentos fallan con código equivocado; ninguno cambia la contraseña
		assertThat(outcomes).hasSize(ATTEMPTS).allMatch("invalid_code"::equals);
		assertThat(passwordEncoder.matches(NEW_PASSWORD, hashOf())).isFalse();

		// Cada intento equivocado tiene que contar: el contador llega al tope de 5, no se queda en 1
		Short attempts = jdbc.queryForObject("""
				select vc.attempts from security.verification_code vc
				join security.app_user u on u.app_user_id = vc.app_user_id
				where u.email = ? and vc.used_at is null
				""", Short.class, email);
		assertThat(attempts).isEqualTo((short) 5);

		// Y el código queda inservible: ni siquiera el correcto sirve ya
		assertThat(confirmFails(realCode).getCode()).isEqualTo("invalid_code");
	}

	private String hashOf() {
		return jdbc.queryForObject(
				"select lc.password_hash from security.login_credentials lc "
						+ "join security.app_user u on u.app_user_id = lc.app_user_id where u.email = ?",
				String.class, email);
	}

}
