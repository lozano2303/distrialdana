package co.distrialdana.security.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.persistence.AccountLockout;
import co.distrialdana.security.persistence.AccountLockoutRepository;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.SessionRevokeReason;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;
import co.distrialdana.security.persistence.VerificationCode;
import co.distrialdana.security.persistence.VerificationPurpose;

/**
 * Recuperar la contraseña con un código por correo (HU-SEC-003, 07-api/authentication.md).
 * <ul>
 * <li>Pedir el código responde igual exista o no la cuenta: nadie averigua qué correos están registrados.</li>
 * <li>La contraseña nueva no puede ser ninguna de las últimas 5: la actual y las 4 anteriores.</li>
 * <li>Al cambiarla se cierran todas las sesiones y se olvidan los fallos de inicio de sesión.</li>
 * </ul>
 */
@Service
public class PasswordResetService {

	private static final String ACTIVE = "active";

	private final AppUserRepository users;

	private final UserProfileRepository profiles;

	private final AccountLockoutRepository lockouts;

	private final VerificationCodes codes;

	private final PasswordChanges passwords;

	private final SessionService sessions;

	private final AccountEmailSender emails;

	private final Clock clock;

	PasswordResetService(AppUserRepository users, UserProfileRepository profiles, AccountLockoutRepository lockouts,
			VerificationCodes codes, PasswordChanges passwords, SessionService sessions, AccountEmailSender emails,
			Clock clock) {
		this.users = users;
		this.profiles = profiles;
		this.lockouts = lockouts;
		this.codes = codes;
		this.passwords = passwords;
		this.sessions = sessions;
		this.emails = emails;
		this.clock = clock;
	}

	/** Envía el código si la cuenta existe y está activa. Si no, no envía nada y responde igual. */
	@Transactional
	public void requestReset(String email, RequestOrigin origin) {
		Optional<AppUser> active = activeUser(email);
		if (active.isEmpty()) {
			codes.pretendToIssue();
			return;
		}
		AppUser user = active.get();
		String firstName = profiles.findById(user.getId()).map(UserProfile::getFirstName).orElse("");
		String code = codes.issue(user, VerificationPurpose.PASSWORD_RESET, now(), origin);
		emails.sendPasswordResetCode(user.getEmail(), firstName, code);
	}

	/**
	 * Cambia la contraseña con el código. Un código equivocado suma un intento y ese intento se guarda aunque la
	 * respuesta sea un error.
	 * <p>
	 * El código se revisa antes que la contraseña: si no, con un código inventado {@code password_recently_used} le
	 * confirmaba a cualquiera cuál es la contraseña de una cuenta, sin gastar intentos ni bloquearla (hallazgo S-03).
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public void confirmReset(String email, String code, String newPassword) {
		Instant now = now();
		AppUser user = activeUser(email).orElseThrow(() -> codes.rejectWithoutCode(code));

		VerificationCode checked = codes.check(user, VerificationPurpose.PASSWORD_RESET, code, now);
		// Si la contraseña se repite, el código no se gasta y la persona puede intentar con otra
		passwords.requireNotRecent(user, newPassword);
		checked.markUsed(now);

		// Si entraba solo con Google, ahora también tiene contraseña
		passwords.apply(user, newPassword, now);
		lockouts.findForUpdateById(user.getId()).ifPresent(AccountLockout::reset);
		sessions.revokeAll(user, SessionRevokeReason.PASSWORD_CHANGE);
	}

	private Optional<AppUser> activeUser(String email) {
		return users.findByEmail(email).filter(found -> ACTIVE.equals(found.getStatus().getCode()));
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

}
