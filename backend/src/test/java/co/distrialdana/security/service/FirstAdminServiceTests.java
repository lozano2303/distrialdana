package co.distrialdana.security.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.net.InetAddress;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;
import co.distrialdana.security.persistence.UserRole;
import co.distrialdana.security.persistence.UserRoleRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import co.distrialdana.security.service.FirstAdminService.Outcome;

@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
class FirstAdminServiceTests {

	private static final String PASSWORD = "la del primer administrador";

	@Autowired
	private FirstAdminService firstAdmin;

	@Autowired
	private PasswordResetService passwordReset;

	@Autowired
	private SessionService sessions;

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
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	@MockitoBean
	private AccountEmailSender emails;

	private String email;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		email = "primer-admin-" + UUID.randomUUID() + "@example.com";
		// La base es compartida: ningún administrador de otras pruebas cuenta como "ya entró"
		jdbc.update("""
				update security.app_user set last_login_at = null where app_user_id in (
				  select ur.app_user_id from security.user_role ur join security.role r using (role_id)
				  where r.code = 'admin')
				""");
	}

	private UUID createUser(UserType type, String role) {
		return tx.execute(t -> {
			AppUser user = users.save(new AppUser(statuses.findByCode("active").orElseThrow(), type, email));
			profiles.save(new UserProfile(user, "Ana", "Gómez"));
			userRoles.save(new UserRole(user, roles.findByCode(role).orElseThrow(), null));
			return user.getId();
		});
	}

	@Test
	void anUnknownEmailBecomesTheFirstAdmin() {
		assertThat(firstAdmin.ensureFirstAdmin(" " + email + " ")).isEqualTo(Outcome.CODE_SENT);

		AppUser user = users.findByEmail(email).orElseThrow();
		assertThat(user.getUserType()).isEqualTo(UserType.INTERNAL);
		assertThat(userRoles.findRoleCodes(user.getId())).containsExactly("admin");
		assertThat(jdbc.queryForObject("select count(*) from security.login_credentials where app_user_id = ?",
				Long.class, user.getId())).isZero();

		// Con el código pone su contraseña y entra
		ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
		verify(emails).sendPasswordResetCode(eq(email), eq("Administrador"), code.capture());
		passwordReset.confirmReset(email, code.getValue(), PASSWORD);
		RequestOrigin origin = new RequestOrigin(InetAddress.ofLiteral("2001:db8:4::1"), "Prueba");
		assertThat(sessions.login(email, PASSWORD, origin).accessToken()).isNotBlank();

		// Ya entró un administrador: no vuelve a hacer nada, ni con otro correo
		assertThat(firstAdmin.ensureFirstAdmin("otro-" + email)).isEqualTo(Outcome.ADMIN_ALREADY_USED);
		assertThat(users.findByEmail("otro-" + email)).isEmpty();
	}

	@Test
	void anExistingInternalAccountGetsTheRole() {
		UUID userId = createUser(UserType.INTERNAL, "billing");

		assertThat(firstAdmin.ensureFirstAdmin(email)).isEqualTo(Outcome.CODE_SENT);

		assertThat(userRoles.findRoleCodes(userId)).containsExactly("admin", "billing");
		verify(emails).sendPasswordResetCode(eq(email), eq("Ana"), anyString());
	}

	@Test
	void customersAndEmptyValuesDoNothing() {
		UUID customer = createUser(UserType.CUSTOMER, "customer");

		assertThat(firstAdmin.ensureFirstAdmin(email)).isEqualTo(Outcome.CUSTOMER_ACCOUNT);
		assertThat(firstAdmin.ensureFirstAdmin(" ")).isEqualTo(Outcome.NO_EMAIL);
		assertThat(firstAdmin.ensureFirstAdmin(null)).isEqualTo(Outcome.NO_EMAIL);

		assertThat(userRoles.findRoleCodes(customer)).containsExactly("customer");
		verify(emails, never()).sendPasswordResetCode(anyString(), anyString(), anyString());
	}

	@Test
	void aSuspendedAccountIsNotTouched() {
		UUID userId = createUser(UserType.INTERNAL, "billing");
		jdbc.update("update security.app_user set user_status_id = (select user_status_id from security.user_status "
				+ "where code = 'suspended') where app_user_id = ?", userId);

		assertThat(firstAdmin.ensureFirstAdmin(email)).isEqualTo(Outcome.INACTIVE_ACCOUNT);
		assertThat(userRoles.findRoleCodes(userId)).containsExactly("billing");
	}

}
