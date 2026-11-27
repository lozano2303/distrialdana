package co.distrialdana.security.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.PasswordChanged;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.LoginCredentials;
import co.distrialdana.security.persistence.LoginCredentialsRepository;
import co.distrialdana.security.persistence.PasswordHistory;
import co.distrialdana.security.persistence.PasswordHistoryRepository;

/**
 * Cambiar la contraseña sin repetir ninguna de las últimas 5: la actual y las 4 anteriores, que son las únicas que se
 * guardan en password_history. Lo usan la recuperación (con código) y el cambio con sesión abierta.
 */
@Component
class PasswordChanges {

	/** Cuántas contraseñas anteriores se guardan, además de la actual: entre las dos son las últimas 5. */
	static final int PREVIOUS_PASSWORDS = 4;

	private final LoginCredentialsRepository credentials;

	private final PasswordHistoryRepository history;

	private final PasswordEncoder passwordEncoder;

	private final ApplicationEventPublisher events;

	PasswordChanges(LoginCredentialsRepository credentials, PasswordHistoryRepository history,
			PasswordEncoder passwordEncoder, ApplicationEventPublisher events) {
		this.credentials = credentials;
		this.history = history;
		this.passwordEncoder = passwordEncoder;
		this.events = events;
	}

	/** 422 password_recently_used si es una de las últimas 5. */
	void requireNotRecent(AppUser user, String newPassword) {
		List<String> recent = new ArrayList<>();
		credentials.findById(user.getId()).ifPresent(found -> recent.add(found.getPasswordHash()));
		history.findByAppUserOrderByCreatedAtDescIdDesc(user)
			.stream()
			.limit(PREVIOUS_PASSWORDS)
			.forEach(old -> recent.add(old.getPasswordHash()));
		for (String hash : recent) {
			if (passwordEncoder.matches(newPassword, hash)) {
				throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "password_recently_used",
						"Esa contraseña ya la usaste", "Elige una que no sea ninguna de tus últimas 5 contraseñas.");
			}
		}
	}

	/** Guarda la contraseña nueva. La actual pasa al historial; si no tenía (entraba solo con Google), la crea. */
	void apply(AppUser user, String newPassword, Instant now) {
		String newHash = passwordEncoder.encode(newPassword);
		Optional<LoginCredentials> current = credentials.findById(user.getId());
		if (current.isPresent()) {
			history.save(new PasswordHistory(user, current.get().getPasswordHash()));
			current.get().changePassword(newHash, now);
		}
		else {
			credentials.save(new LoginCredentials(user, newHash));
		}
		List<PasswordHistory> all = history.findByAppUserOrderByCreatedAtDescIdDesc(user);
		if (all.size() > PREVIOUS_PASSWORDS) {
			history.deleteAll(all.subList(PREVIOUS_PASSWORDS, all.size()));
		}
		events.publishEvent(PasswordChanged.of(user.getId(), now));
	}

}
