package co.distrialdana.security.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.AuditLog;
import co.distrialdana.security.persistence.AuditLogRepository;
import co.distrialdana.security.persistence.RoleRepository;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;
import co.distrialdana.security.persistence.UserRole;
import co.distrialdana.security.persistence.UserRoleRepository;
import co.distrialdana.security.persistence.UserStatus;
import co.distrialdana.security.persistence.UserStatusHistory;
import co.distrialdana.security.persistence.UserStatusHistoryRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import co.distrialdana.security.persistence.VerificationPurpose;

/**
 * El primer administrador de un ambiente (TD-021). El registro solo crea clientes, así que al arrancar la API, si
 * ningún administrador ha entrado nunca, se crea uno con el correo de {@code DISTRIALDANA_BOOTSTRAP_ADMIN_EMAIL}.
 * <ul>
 * <li>La cuenta queda activa, interna, con el rol admin y sin contraseña. Le llega un código de recuperación para
 * ponerla: así se demuestra que el correo es suyo. También puede entrar con Google.</li>
 * <li>Si el correo ya tiene una cuenta interna activa, solo le agrega el rol y le envía el código.</li>
 * <li>Cuando un administrador entra por primera vez, esto deja de hacer cualquier cosa. Si el correo tenía un error,
 * se corrige la variable y se reinicia: la cuenta equivocada nunca entró, así que no lo impide.</li>
 * <li>Nunca recibe ni guarda una contraseña.</li>
 * </ul>
 */
@Service
public class FirstAdminService {

	/** Qué pasó al arrancar, para el registro de la aplicación (sin el correo). */
	public enum Outcome {

		NO_EMAIL, ADMIN_ALREADY_USED, CODE_SENT, CUSTOMER_ACCOUNT, INACTIVE_ACCOUNT

	}

	private static final String ADMIN = "admin";

	private static final String ACTIVE = "active";

	private final AppUserRepository users;

	private final UserProfileRepository profiles;

	private final UserStatusRepository statuses;

	private final UserStatusHistoryRepository statusHistory;

	private final RoleRepository roles;

	private final UserRoleRepository userRoles;

	private final AuditLogRepository audit;

	private final VerificationCodes codes;

	private final AccountEmailSender emails;

	private final Clock clock;

	// Muchas dependencias porque crear la cuenta toca casi todas las tablas de security, como el registro
	FirstAdminService(AppUserRepository users, UserProfileRepository profiles, UserStatusRepository statuses,
			UserStatusHistoryRepository statusHistory, RoleRepository roles, UserRoleRepository userRoles,
			AuditLogRepository audit, VerificationCodes codes, AccountEmailSender emails, Clock clock) {
		this.users = users;
		this.profiles = profiles;
		this.statuses = statuses;
		this.statusHistory = statusHistory;
		this.roles = roles;
		this.userRoles = userRoles;
		this.audit = audit;
		this.codes = codes;
		this.emails = emails;
		this.clock = clock;
	}

	@Transactional
	public Outcome ensureFirstAdmin(String email) {
		if (email == null || email.isBlank()) {
			return Outcome.NO_EMAIL;
		}
		if (userRoles.countActiveUsedWithRole(ADMIN) > 0) {
			return Outcome.ADMIN_ALREADY_USED;
		}
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		String address = email.strip();
		Optional<AppUser> existing = users.findByEmail(address);
		AppUser user;
		String firstName;
		if (existing.isEmpty()) {
			user = create(address);
			firstName = "Administrador";
		}
		else {
			user = existing.get();
			if (user.getUserType() != UserType.INTERNAL) {
				return Outcome.CUSTOMER_ACCOUNT;
			}
			if (!ACTIVE.equals(user.getStatus().getCode())) {
				return Outcome.INACTIVE_ACCOUNT;
			}
			if (!userRoles.findRoleCodes(user.getId()).contains(ADMIN)) {
				userRoles.save(new UserRole(user, roles.findByCode(ADMIN).orElseThrow(), null));
			}
			firstName = profiles.findById(user.getId()).map(UserProfile::getFirstName).orElse("");
		}
		String code = codes.issue(user, VerificationPurpose.PASSWORD_RESET, now, new RequestOrigin(null, "arranque"));
		emails.sendPasswordResetCode(address, firstName, code);
		return Outcome.CODE_SENT;
	}

	private AppUser create(String email) {
		UserStatus active = statuses.findByCode(ACTIVE).orElseThrow();
		AppUser user = users.save(new AppUser(active, UserType.INTERNAL, email));
		profiles.save(new UserProfile(user, "Administrador", "Inicial"));
		userRoles.save(new UserRole(user, roles.findByCode(ADMIN).orElseThrow(), null));
		statusHistory.save(new UserStatusHistory(user, active, null, "Primer administrador, creado al arrancar"));
		audit.save(new AuditLog(null, "security", "user.bootstrap_admin", "app_user", user.getId().toString(), null,
				"{\"roles\":[\"admin\"]}", null));
		return user;
	}

}
