package co.distrialdana.security.service;

import java.time.Clock;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LoginCredentialsRepository;

/**
 * Pedir la contraseña otra vez con la sesión abierta (07-api/authentication.md#reautenticación). Por ahora solo para
 * cerrar otras sesiones (ADR-006); firmar órdenes de compra llega con compras (ADR-015).
 */
@Service
public class Reauthentication {

	/** Cerrar otra sesión o todas las demás. */
	public static final String SESSIONS = "sessions";

	private final AppUserRepository users;

	private final LoginCredentialsRepository credentials;

	private final SessionService sessions;

	private final ReauthTokens tokens;

	private final Clock clock;

	Reauthentication(AppUserRepository users, LoginCredentialsRepository credentials, SessionService sessions,
			ReauthTokens tokens, Clock clock) {
		this.users = users;
		this.credentials = credentials;
		this.sessions = sessions;
		this.tokens = tokens;
		this.clock = clock;
	}

	/** Un token de reautenticación. La contraseña mal escrita cuenta para el bloqueo, como al iniciar sesión. */
	@Transactional(noRollbackFor = ApiException.class)
	public String reauthenticate(UUID userId, UUID sessionId, String password, String purpose, RequestOrigin origin) {
		if (!SESSIONS.equals(purpose)) {
			// signing exige el permiso de aprobar órdenes de compra, que todavía nadie tiene (v0.3)
			throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "No tienes permiso",
					"Tu cuenta no puede firmar órdenes de compra.");
		}
		AppUser user = users.findById(userId)
			.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Inicia sesión",
					"El token de acceso no es válido."));
		sessions.verifyPasswordToReauthenticate(user, sessionId, password, origin);
		return tokens.issue(userId, sessionId, purpose, clock.instant());
	}

	/**
	 * 403 con {@code reauthentication_required} si falta el token de reautenticación o no sirve. Una cuenta sin
	 * contraseña (solo Google) no tiene qué confirmar y pasa (por confirmar si vuelve a entrar con Google).
	 */
	@Transactional(readOnly = true)
	public void require(UUID userId, UUID sessionId, String reauthToken, String purpose) {
		if (!credentials.existsById(userId)) {
			return;
		}
		if (!tokens.isValid(reauthToken, userId, sessionId, purpose)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "reauthentication_required", "Confirma tu contraseña",
					"Para cerrar sesiones escribe otra vez tu contraseña.");
		}
	}

	public static long validitySeconds() {
		return ReauthTokens.VALIDITY.toSeconds();
	}

}
