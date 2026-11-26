package co.distrialdana.security.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.persistence.AccountLockout;
import co.distrialdana.security.persistence.AccountLockoutRepository;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LoginCredentials;
import co.distrialdana.security.persistence.LoginCredentialsRepository;
import co.distrialdana.security.persistence.PasswordHistory;
import co.distrialdana.security.persistence.PasswordHistoryRepository;
import co.distrialdana.security.persistence.SessionRevokeReason;
import co.distrialdana.security.persistence.UserProfile;
import co.distrialdana.security.persistence.UserProfileRepository;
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

	/** Cuántas contraseñas anteriores se guardan, además de la actual: entre las dos son las últimas 5. */
	static final int PREVIOUS_PASSWORDS = 4;

	private static final String ACTIVE = "active";

	private final AppUserRepository users;

	private final UserProfileRepository profiles;

	private final LoginCredentialsRepository credentials;

	private final PasswordHistoryRepository history;

	private final AccountLockoutRepository lockouts;

	private final VerificationCodes codes;

	private final SessionService sessions;

	private final PasswordEncoder passwordEncoder;

	private final AccountEmailSender emails;

	private final Clock clock;

	PasswordResetService(AppUserRepository users, UserProfileRepository profiles, LoginCredentialsRepository credentials,
			PasswordHistoryRepository history, AccountLockoutRepository lockouts, VerificationCodes codes,
			SessionService sessions, PasswordEncoder passwordEncoder, AccountEmailSender emails, Clock clock) {
		this.users = users;
		this.profiles = profiles;
		this.credentials = credentials;
		this.history = history;
		this.lockouts = lockouts;
		this.codes = codes;
		this.sessions = sessions;
		this.passwordEncoder = passwordEncoder;
		this.emails = emails;
		this.clock = clock;
	}

	/** Envía el código si la cuenta existe y está activa. Si no, no hace nada y responde igual. */
	@Transactional
	public void requestReset(String email, RequestOrigin origin) {
		Optional<AppUser> active = activeUser(email);
		if (active.isEmpty()) {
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
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public void confirmReset(String email, String code, String newPassword) {
		Instant now = now();
		AppUser user = activeUser(email).orElseThrow(VerificationCodes::invalidCode);
		Optional<LoginCredentials> current = credentials.findById(user.getId());
		List<PasswordHistory> previous = history.findByAppUserOrderByCreatedAtDescIdDesc(user);

		// Primero la contraseña: si se repite, el código no se gasta y la persona puede intentar con otra
		requireNotRecent(newPassword, current, previous);
		codes.consume(user, VerificationPurpose.PASSWORD_RESET, code, now);

		String newHash = passwordEncoder.encode(newPassword);
		if (current.isPresent()) {
			history.save(new PasswordHistory(user, current.get().getPasswordHash()));
			current.get().changePassword(newHash, now);
		}
		else {
			// Entraba solo con Google: ahora también tiene contraseña
			credentials.save(new LoginCredentials(user, newHash));
		}
		trimHistory(user);
		lockouts.findById(user.getId()).ifPresent(AccountLockout::reset);
		sessions.revokeAll(user, SessionRevokeReason.PASSWORD_CHANGE);
	}

	private void requireNotRecent(String newPassword, Optional<LoginCredentials> current,
			List<PasswordHistory> previous) {
		List<String> recent = new ArrayList<>();
		current.ifPresent(found -> recent.add(found.getPasswordHash()));
		previous.stream().limit(PREVIOUS_PASSWORDS).forEach(old -> recent.add(old.getPasswordHash()));
		for (String hash : recent) {
			if (passwordEncoder.matches(newPassword, hash)) {
				throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "password_recently_used",
						"Esa contraseña ya la usaste", "Elige una que no sea ninguna de tus últimas 5 contraseñas.");
			}
		}
	}

	/** Se guardan solo las 4 anteriores más recientes: con la actual son las últimas 5. */
	private void trimHistory(AppUser user) {
		List<PasswordHistory> all = history.findByAppUserOrderByCreatedAtDescIdDesc(user);
		if (all.size() > PREVIOUS_PASSWORDS) {
			history.deleteAll(all.subList(PREVIOUS_PASSWORDS, all.size()));
		}
	}

	private Optional<AppUser> activeUser(String email) {
		return users.findByEmail(email).filter(found -> ACTIVE.equals(found.getStatus().getCode()));
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

}
