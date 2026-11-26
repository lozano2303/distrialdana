package co.distrialdana.security.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.TestcontainersConfiguration;
import jakarta.persistence.EntityManager;

/**
 * Guarda y vuelve a leer cada entidad de security contra PostgreSQL 18 real, con el esquema de las migraciones.
 * Comprueba que el mapeo coincide con lo que acepta la base: enums, citext, inet, jsonb, llaves compartidas
 * y restricciones CHECK.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.flyway.enabled=true")
@Transactional
class SecurityPersistenceTests {

	private static final InetAddress IP = InetAddress.ofLiteral("192.0.2.10");

	@Autowired
	private EntityManager em;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private RoleRepository roles;

	@Autowired
	private JdbcTemplate jdbc;

	private AppUser user;

	@BeforeEach
	void createUser() {
		user = new AppUser(statuses.findByCode("active").orElseThrow(), UserType.INTERNAL, "usuario@example.com");
		em.persist(user);
	}

	private <T> T reload(T entity, Object id) {
		em.flush();
		em.clear();
		@SuppressWarnings("unchecked")
		Class<T> type = (Class<T>) entity.getClass();
		return em.find(type, id);
	}

	@Test
	void catalogsComeFromTheMigration() {
		UserStatus active = statuses.findByCode("active").orElseThrow();
		Role admin = roles.findByCode("admin").orElseThrow();

		assertThat(active.getId()).isNotNull();
		assertThat(active.getCode()).isEqualTo("active");
		assertThat(active.getDescription()).isNotBlank();
		assertThat(active.getCreatedAt()).isNotNull();
		assertThat(admin.getName()).isEqualTo("Administrador");
		assertThat(admin.getDescription()).isNotBlank();
		assertThat(admin.getUserType()).isEqualTo(UserType.INTERNAL);
		assertThat(admin.getCreatedAt()).isNotNull();
		assertThat(roles.findByCode("customer").orElseThrow().getUserType()).isEqualTo(UserType.CUSTOMER);
	}

	@Test
	void profileAndCredentialsShareTheUserId() {
		UserProfile profile = new UserProfile(user, "Ana", "Pérez");
		LoginCredentials credentials = new LoginCredentials(user, "{argon2}hash-de-prueba");
		em.persist(profile);
		em.persist(credentials);

		UserProfile savedProfile = reload(profile, user.getId());
		LoginCredentials savedCredentials = em.find(LoginCredentials.class, user.getId());

		assertThat(savedProfile.getId()).isEqualTo(user.getId());
		assertThat(savedProfile.getAppUser().getEmail()).isEqualTo("usuario@example.com");
		assertThat(savedProfile.getFirstName()).isEqualTo("Ana");
		assertThat(savedProfile.getLastName()).isEqualTo("Pérez");
		assertThat(savedProfile.getDocumentType()).isNull();
		assertThat(savedProfile.getDocumentNumber()).isNull();
		assertThat(savedProfile.getPhone()).isNull();
		assertThat(savedProfile.getCreatedAt()).isNotNull();
		assertThat(savedProfile.getUpdatedAt()).isNotNull();
		assertThat(savedCredentials.getId()).isEqualTo(user.getId());
		assertThat(savedCredentials.getAppUser().getId()).isEqualTo(user.getId());
		assertThat(savedCredentials.getPasswordHash()).startsWith("{argon2}");
		assertThat(savedCredentials.getPasswordChangedAt()).isNotNull();
		assertThat(savedCredentials.getCreatedAt()).isNotNull();
		assertThat(savedCredentials.getUpdatedAt()).isNotNull();
	}

	@Test
	void statusHistoryAndPasswordHistoryKeepTheirRecords() {
		UserStatusHistory change = new UserStatusHistory(user, user.getStatus(), null, "Activó su cuenta con el código");
		PasswordHistory oldPassword = new PasswordHistory(user, "{argon2}anterior");
		em.persist(change);
		em.persist(oldPassword);

		UserStatusHistory savedChange = reload(change, change.getId());
		PasswordHistory savedPassword = em.find(PasswordHistory.class, oldPassword.getId());

		assertThat(savedChange.getAppUser().getId()).isEqualTo(user.getId());
		assertThat(savedChange.getStatus().getCode()).isEqualTo("active");
		assertThat(savedChange.getChangedBy()).isNull();
		assertThat(savedChange.getReason()).contains("código");
		assertThat(savedChange.getCreatedAt()).isNotNull();
		assertThat(savedPassword.getAppUser().getId()).isEqualTo(user.getId());
		assertThat(savedPassword.getPasswordHash()).isEqualTo("{argon2}anterior");
		assertThat(savedPassword.getCreatedAt()).isNotNull();
	}

	@Test
	void rolesAndPermissionsAreLinked() {
		Permission approve = new Permission("purchase_order.approve", "Aprobar órdenes de compra", "purchasing",
				"Firma una orden de compra");
		em.persist(approve);
		Role treasury = roles.findByCode("treasury").orElseThrow();
		jdbc.update("insert into security.role_permission (role_id, permission_id) values (?, ?)", treasury.getId(),
				approve.getId());
		UserRole assignment = new UserRole(user, treasury, null);
		em.persist(assignment);

		UserRole saved = reload(assignment, assignment.getId());
		Role savedRole = em.find(Role.class, treasury.getId());
		Permission savedPermission = savedRole.getPermissions().iterator().next();

		assertThat(saved.getAppUser().getId()).isEqualTo(user.getId());
		assertThat(saved.getRole().getCode()).isEqualTo("treasury");
		assertThat(saved.getAssignedBy()).isNull();
		assertThat(saved.getCreatedAt()).isNotNull();
		assertThat(savedPermission.getCode()).isEqualTo("purchase_order.approve");
		assertThat(savedPermission.getName()).isNotBlank();
		assertThat(savedPermission.getModule()).isEqualTo("purchasing");
		assertThat(savedPermission.getDescription()).isNotBlank();
		assertThat(savedPermission.getCreatedAt()).isNotNull();
	}

	@Test
	void verificationCodeStoresItsPurposeAndIp() {
		Instant expires = Instant.now().plus(15, ChronoUnit.MINUTES);
		VerificationCode code = new VerificationCode(user, VerificationPurpose.EMAIL_CHANGE, "hash-del-codigo",
				"nuevo@example.com", expires, IP);
		em.persist(code);

		VerificationCode saved = reload(code, code.getId());

		assertThat(saved.getAppUser().getId()).isEqualTo(user.getId());
		assertThat(saved.getPurpose()).isEqualTo(VerificationPurpose.EMAIL_CHANGE);
		assertThat(saved.getCodeHash()).isEqualTo("hash-del-codigo");
		assertThat(saved.getTargetEmail()).isEqualTo("nuevo@example.com");
		assertThat(saved.getAttempts()).isZero();
		assertThat(saved.getExpiresAt()).isNotNull();
		assertThat(saved.getUsedAt()).isNull();
		assertThat(saved.getIpAddress()).isEqualTo(IP);
		assertThat(saved.getCreatedAt()).isNotNull();
		assertThat(jdbc.queryForObject("select purpose::text from security.verification_code where verification_code_id = ?",
				String.class, code.getId())).isEqualTo("email_change");
	}

	@Test
	void sessionAndRefreshTokenAreSaved() {
		AuthSession session = new AuthSession(user, UUID.randomUUID(), IP, "Navegador de prueba", Instant.now(),
				Instant.now().plus(7, ChronoUnit.DAYS));
		em.persist(session);
		RefreshToken token = new RefreshToken(session, "hash-del-token", Instant.now().plus(7, ChronoUnit.DAYS));
		em.persist(token);

		RefreshToken savedToken = reload(token, token.getId());
		AuthSession savedSession = em.find(AuthSession.class, session.getId());

		assertThat(savedSession.getAppUser().getId()).isEqualTo(user.getId());
		assertThat(savedSession.getJti()).isEqualTo(session.getJti());
		assertThat(savedSession.getIpAddress()).isEqualTo(IP);
		assertThat(savedSession.getUserAgent()).isEqualTo("Navegador de prueba");
		assertThat(savedSession.getExpiresAt()).isNotNull();
		assertThat(savedSession.getRevokedAt()).isNull();
		assertThat(savedSession.getRevokeReason()).isNull();
		assertThat(savedSession.getCreatedAt()).isNotNull();
		assertThat(savedToken.getSession().getId()).isEqualTo(session.getId());
		assertThat(savedToken.getTokenHash()).isEqualTo("hash-del-token");
		assertThat(savedToken.getReplacedById()).isNull();
		assertThat(savedToken.getExpiresAt()).isNotNull();
		assertThat(savedToken.getRevokedAt()).isNull();
		assertThat(savedToken.getCreatedAt()).isNotNull();
	}

	@Test
	void loginAttemptsAndLockoutAreSaved() {
		LoginAttempt failed = new LoginAttempt(null, "Nadie@Example.com", false, LoginFailureReason.UNKNOWN_EMAIL, IP,
				"Navegador de prueba");
		em.persist(failed);
		AccountLockout lockout = new AccountLockout(user);
		em.persist(lockout);

		LoginAttempt savedAttempt = reload(failed, failed.getId());
		AccountLockout savedLockout = em.find(AccountLockout.class, user.getId());

		assertThat(savedAttempt.getAppUser()).isNull();
		assertThat(savedAttempt.getEmailAttempted()).isEqualTo("Nadie@Example.com");
		assertThat(savedAttempt.isSuccessful()).isFalse();
		assertThat(savedAttempt.getFailureReason()).isEqualTo(LoginFailureReason.UNKNOWN_EMAIL);
		assertThat(savedAttempt.getIpAddress()).isEqualTo(IP);
		assertThat(savedAttempt.getUserAgent()).isEqualTo("Navegador de prueba");
		assertThat(savedAttempt.getCreatedAt()).isNotNull();
		assertThat(savedLockout.getId()).isEqualTo(user.getId());
		assertThat(savedLockout.getAppUser().getId()).isEqualTo(user.getId());
		assertThat(savedLockout.getFailedAttempts()).isZero();
		assertThat(savedLockout.getWindowStartedAt()).isNull();
		assertThat(savedLockout.getLockedUntil()).isNull();
		assertThat(savedLockout.getCreatedAt()).isNotNull();
		assertThat(savedLockout.getUpdatedAt()).isNotNull();
	}

	@Test
	void googleAccountIsLinked() {
		OAuthAccount google = new OAuthAccount(user, OAuthProvider.GOOGLE, "id-de-google", "usuario@example.com");
		em.persist(google);

		OAuthAccount saved = reload(google, google.getId());

		assertThat(saved.getAppUser().getId()).isEqualTo(user.getId());
		assertThat(saved.getProvider()).isEqualTo(OAuthProvider.GOOGLE);
		assertThat(saved.getProviderUserId()).isEqualTo("id-de-google");
		assertThat(saved.getEmail()).isEqualTo("usuario@example.com");
		assertThat(saved.getLastUsedAt()).isNull();
		assertThat(saved.getCreatedAt()).isNotNull();
	}

	@Test
	void policyAcceptanceKeepsTheEvidence() {
		LegalDocument policy = new LegalDocument(LegalDocumentType.PRIVACY_POLICY, "1.0", "Política de datos",
				"https://example.com/politica-1.0", Instant.now());
		em.persist(policy);
		PolicyAcceptance acceptance = new PolicyAcceptance(user, policy, IP, "Navegador de prueba");
		em.persist(acceptance);

		PolicyAcceptance saved = reload(acceptance, acceptance.getId());
		LegalDocument savedPolicy = saved.getLegalDocument();

		assertThat(saved.getAppUser().getId()).isEqualTo(user.getId());
		assertThat(saved.getIpAddress()).isEqualTo(IP);
		assertThat(saved.getUserAgent()).isEqualTo("Navegador de prueba");
		assertThat(saved.getCreatedAt()).isNotNull();
		assertThat(savedPolicy.getId()).isEqualTo(policy.getId());
		assertThat(savedPolicy.getDocumentType()).isEqualTo(LegalDocumentType.PRIVACY_POLICY);
		assertThat(savedPolicy.getVersion()).isEqualTo("1.0");
		assertThat(savedPolicy.getTitle()).isEqualTo("Política de datos");
		assertThat(savedPolicy.getContentUrl()).startsWith("https://");
		assertThat(savedPolicy.getEffectiveFrom()).isNotNull();
		assertThat(savedPolicy.getCreatedAt()).isNotNull();
	}

	@Test
	void auditLogStoresJsonValues() {
		AuditLog entry = new AuditLog(user, "security", "user_role.assign", "user_role", user.getId().toString(), null,
				"{\"role\": \"treasury\"}", IP);
		em.persist(entry);

		AuditLog saved = reload(entry, entry.getId());

		assertThat(saved.getAppUser().getId()).isEqualTo(user.getId());
		assertThat(saved.getModule()).isEqualTo("security");
		assertThat(saved.getAction()).isEqualTo("user_role.assign");
		assertThat(saved.getEntityName()).isEqualTo("user_role");
		assertThat(saved.getEntityId()).isEqualTo(user.getId().toString());
		assertThat(saved.getOldValues()).isNull();
		assertThat(saved.getNewValues()).contains("treasury");
		assertThat(saved.getIpAddress()).isEqualTo(IP);
		assertThat(saved.getCreatedAt()).isNotNull();
		assertThat(jdbc.queryForObject("select new_values ->> 'role' from security.audit_log where audit_log_id = ?",
				String.class, entry.getId())).isEqualTo("treasury");
	}

}
