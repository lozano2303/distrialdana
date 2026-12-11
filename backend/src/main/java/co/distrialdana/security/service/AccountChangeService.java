package co.distrialdana.security.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.SessionRevokeReason;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;
import co.distrialdana.security.persistence.VerificationCode;
import co.distrialdana.security.persistence.VerificationPurpose;

/**
 * Cambiar la contraseña o el correo con la sesión abierta (POST /me/password, /me/email y /me/email/confirm).
 * <ul>
 * <li>Las dos piden la contraseña actual. Una equivocada cuenta para el bloqueo, como al iniciar sesión.</li>
 * <li>Cambiar la contraseña cierra las demás sesiones y avisa por correo.</li>
 * <li>El correo nuevo se confirma con un código que llega a él. Si ya es de otra cuenta, la respuesta es la misma y a
 * ese correo llega un aviso en vez del código: nadie averigua qué correos están registrados.</li>
 * <li>Al confirmar el correo nuevo se avisa al anterior.</li>
 * </ul>
 */
@Service
public class AccountChangeService {

	private final AppUserRepository users;

	private final UserProfileRepository profiles;

	private final SessionService sessions;

	private final PasswordChanges passwords;

	private final VerificationCodes codes;

	private final AccountEmailSender emails;

	private final Clock clock;

	AccountChangeService(AppUserRepository users, UserProfileRepository profiles, SessionService sessions,
			PasswordChanges passwords, VerificationCodes codes, AccountEmailSender emails, Clock clock) {
		this.users = users;
		this.profiles = profiles;
		this.sessions = sessions;
		this.passwords = passwords;
		this.codes = codes;
		this.emails = emails;
		this.clock = clock;
	}

	/** Cambia la contraseña y cierra las demás sesiones. La actual sigue abierta. */
	@Transactional(noRollbackFor = ApiException.class)
	public void changePassword(UUID userId, UUID currentSessionId, String currentPassword, String newPassword,
			RequestOrigin origin) {
		AppUser user = user(userId);
		sessions.verifyPassword(user, currentPassword, origin);
		passwords.requireNotRecent(user, newPassword);
		passwords.apply(user, newPassword, now());
		sessions.revokeOthers(userId, currentSessionId, SessionRevokeReason.PASSWORD_CHANGE);
		// El correo de aviso sale de la cola de notificaciones, con el evento PasswordChanged
	}

	/** Envía el código al correo nuevo, o el aviso si ese correo ya tiene cuenta. Responde igual en los dos casos. */
	@Transactional(noRollbackFor = ApiException.class)
	public void requestEmailChange(UUID userId, String newEmail, String password, RequestOrigin origin) {
		AppUser user = user(userId);
		sessions.verifyPassword(user, password, origin);
		if (sameEmail(user.getEmail(), newEmail)) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "same_email", "Ese ya es tu correo",
					"Escribe un correo distinto al que tienes hoy.");
		}
		if (users.findByEmail(newEmail).isPresent()) {
			codes.pretendToIssue();
			emails.sendEmailInUse(newEmail);
			return;
		}
		String code = codes.issue(user, VerificationPurpose.EMAIL_CHANGE, newEmail, now(), origin);
		emails.sendEmailChangeCode(newEmail, firstName(user), code);
	}

	/** Cambia el correo con el código que llegó al nuevo, y avisa al anterior. */
	@Transactional(noRollbackFor = ApiException.class)
	public void confirmEmailChange(UUID userId, String code) {
		Instant now = now();
		AppUser user = user(userId);
		VerificationCode used = codes.consume(user, VerificationPurpose.EMAIL_CHANGE, code, now);
		String newEmail = used.getTargetEmail();
		if (users.findByEmail(newEmail).isPresent()) {
			// Otra cuenta lo tomó después de pedir el código
			throw new ApiException(HttpStatus.CONFLICT, "email_taken", "Ese correo ya tiene una cuenta",
					"Otra cuenta empezó a usar ese correo. Elige uno distinto.");
		}
		String oldEmail = user.getEmail();
		user.changeEmail(newEmail, now);
		emails.sendEmailChanged(oldEmail, firstName(user), mask(newEmail));
	}

	/** Para el aviso al correo anterior: {@code l***@example.com}. */
	static String mask(String email) {
		int at = email.indexOf('@');
		if (at <= 0) {
			return "***";
		}
		return email.charAt(0) + "***" + email.substring(at);
	}

	private static boolean sameEmail(String current, String requested) {
		return current.toLowerCase(Locale.ROOT).equals(requested.strip().toLowerCase(Locale.ROOT));
	}

	private AppUser user(UUID userId) {
		return users.findById(userId)
			.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"La sesión ya no es válida."));
	}

	private String firstName(AppUser user) {
		return profiles.findById(user.getId()).map(UserProfile::getFirstName).orElse("");
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

}
