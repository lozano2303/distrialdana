package co.distrialdana.security.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.platform.ApiException;
import co.distrialdana.platform.ClientNetwork;
import co.distrialdana.security.AccountLocked;
import co.distrialdana.security.SessionClosedAfterFailedReauth;
import co.distrialdana.security.SessionRevoked;
import co.distrialdana.security.persistence.AccountLockout;
import co.distrialdana.security.persistence.AccountLockoutRepository;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.AuthSession;
import co.distrialdana.security.persistence.AuthSessionRepository;
import co.distrialdana.security.persistence.LoginAttempt;
import co.distrialdana.security.persistence.LoginAttemptRepository;
import co.distrialdana.security.persistence.LoginCredentials;
import co.distrialdana.security.persistence.LoginCredentialsRepository;
import co.distrialdana.security.persistence.LoginFailureReason;
import co.distrialdana.security.persistence.RefreshToken;
import co.distrialdana.security.persistence.RefreshTokenRepository;
import co.distrialdana.security.persistence.SessionRevokeReason;
import co.distrialdana.security.persistence.UserRoleRepository;

/**
 * Inicio de sesión con correo y contraseña, renovación y cierre (HU-SEC-002, HU-SEC-004, ADR-006,
 * 07-api/authentication.md).
 * <ul>
 * <li>Correo inexistente y contraseña mala responden igual: 401 invalid_credentials.</li>
 * <li>5 fallos en 15 minutos bloquean la cuenta 15 minutos (423); máximo 20 intentos por IP en 15 minutos (429).</li>
 * <li>Cada intento queda en login_attempt. Los fallos se guardan aunque la respuesta sea un error.</li>
 * <li>El token de renovación rota en cada uso. Si llega uno ya usado, se revoca la sesión completa.</li>
 * </ul>
 */
@Service
public class SessionService {

	static final int MAX_ATTEMPTS_PER_IP = 20;

	static final Duration IP_WINDOW = Duration.ofMinutes(15);

	private static final String ACTIVE = "active";

	private static final String PENDING_ACTIVATION = "pending_activation";

	private static final int REFRESH_TOKEN_BYTES = 32;

	private final SecureRandom random = new SecureRandom();

	private final AppUserRepository users;

	private final LoginCredentialsRepository credentials;

	private final AccountLockoutRepository lockouts;

	private final LoginAttemptRepository attempts;

	private final AuthSessionRepository sessions;

	private final RefreshTokenRepository refreshTokens;

	private final UserRoleRepository userRoles;

	private final PasswordEncoder passwordEncoder;

	private final AccessTokens accessTokens;

	private final ApplicationEventPublisher events;

	private final OpenSessions openSessions;

	private final Clock clock;

	private final TransactionTemplate transactions;

	/** Para que un correo inexistente tarde lo mismo que una contraseña mala. */
	private final String dummyHash;

	SessionService(AppUserRepository users, LoginCredentialsRepository credentials, AccountLockoutRepository lockouts,
			LoginAttemptRepository attempts, AuthSessionRepository sessions, RefreshTokenRepository refreshTokens,
			UserRoleRepository userRoles, PasswordEncoder passwordEncoder, AccessTokens accessTokens,
			ApplicationEventPublisher events, OpenSessions openSessions, Clock clock,
			PlatformTransactionManager transactionManager) {
		this.users = users;
		this.credentials = credentials;
		this.lockouts = lockouts;
		this.attempts = attempts;
		this.sessions = sessions;
		this.refreshTokens = refreshTokens;
		this.userRoles = userRoles;
		this.passwordEncoder = passwordEncoder;
		this.accessTokens = accessTokens;
		this.events = events;
		this.openSessions = openSessions;
		this.clock = clock;
		this.transactions = new TransactionTemplate(transactionManager);
		this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
	}

	/**
	 * Inicia sesión con correo y contraseña. Argon2 se calcula entre dos transacciones cortas, sin una conexión de la
	 * base tomada: con la transacción abierta, unos 12 logins por segundo desde muchas IPs tomaban las 10 conexiones y
	 * se caía también el catálogo (hallazgo F-01 de las pruebas de ruptura).
	 */
	public SessionTokens login(String email, String password, RequestOrigin origin) {
		LoginCandidate candidate = inTransaction(() -> findCandidate(email, origin));
		boolean matches = passwordEncoder.matches(password, candidate.hash());
		return inTransaction(() -> concludeLogin(candidate.userId(), matches, email, origin));
	}

	/** Lo que hace falta para revisar la contraseña: la cuenta, si existe, y su hash (o uno de mentira). */
	private record LoginCandidate(UUID userId, String hash) {
	}

	private LoginCandidate findCandidate(String email, RequestOrigin origin) {
		Instant now = now();
		requireIpBelowLimit(email, origin, now);
		AppUser user = users.findByEmail(email).orElse(null);
		if (user == null) {
			// El hash de mentira hace que un correo inexistente tarde lo mismo que una contraseña mala
			return new LoginCandidate(null, dummyHash);
		}
		AccountLockout lockout = lockouts.findById(user.getId()).orElse(null);
		if (lockout != null && lockout.isLocked(now)) {
			record(user, email, LoginFailureReason.ACCOUNT_LOCKED, origin);
			throw locked(Duration.between(now, lockout.getLockedUntil()));
		}
		String hash = credentials.findById(user.getId()).map(LoginCredentials::getPasswordHash).orElse(dummyHash);
		return new LoginCandidate(user.getId(), hash);
	}

	private SessionTokens concludeLogin(UUID userId, boolean matches, String email, RequestOrigin origin) {
		Instant now = now();
		AppUser user = userId == null ? null : users.findById(userId).orElse(null);
		if (user == null) {
			record(null, email, LoginFailureReason.UNKNOWN_EMAIL, origin);
			throw invalidCredentials();
		}

		// Otra vez, con la fila bloqueada (S-04): otro intento pudo bloquear la cuenta mientras se calculaba el hash
		AccountLockout lockout = lockedCounter(user);
		if (lockout.isLocked(now)) {
			record(user, email, LoginFailureReason.ACCOUNT_LOCKED, origin);
			throw locked(Duration.between(now, lockout.getLockedUntil()));
		}

		if (!matches) {
			record(user, email, LoginFailureReason.BAD_PASSWORD, origin);
			if (lockout.registerFailure(now)) {
				events.publishEvent(AccountLocked.of(user.getId(), lockout.getLockedUntil()));
			}
			throw invalidCredentials();
		}

		// La contraseña es correcta: ahora sí se puede decir por qué no entra
		String status = user.getStatus().getCode();
		if (PENDING_ACTIVATION.equals(status)) {
			record(user, email, LoginFailureReason.EMAIL_NOT_VERIFIED, origin);
			throw new ApiException(HttpStatus.FORBIDDEN, "email_not_verified", "Falta activar la cuenta",
					"Escribe el código que te llegó al correo para activar tu cuenta.");
		}
		if (!ACTIVE.equals(status)) {
			record(user, email, LoginFailureReason.ACCOUNT_INACTIVE, origin);
			throw new ApiException(HttpStatus.FORBIDDEN, "account_inactive", "La cuenta no está activa",
					"Tu cuenta está suspendida o inactiva. Comunícate con la empresa.");
		}

		lockout.reset();
		return openSession(user, email, origin);
	}

	/**
	 * Corre el trabajo en una transacción propia que se confirma aunque termine en un ApiException, como
	 * {@code noRollbackFor}: el intento fallido tiene que quedar guardado. La excepción sale después del commit.
	 */
	private <T> T inTransaction(Supplier<T> work) {
		ApiException[] failure = new ApiException[1];
		T result = transactions.execute(status -> {
			try {
				return work.get();
			}
			catch (ApiException ex) {
				failure[0] = ex;
				return null;
			}
		});
		if (failure[0] != null) {
			throw failure[0];
		}
		return result;
	}

	/**
	 * Abre una sesión para una cuenta que ya demostró quién es (con su contraseña o con Google) y está activa. Deja el
	 * intento exitoso en login_attempt.
	 */
	@Transactional
	public SessionTokens openSession(AppUser user, String email, RequestOrigin origin) {
		Instant now = now();
		user.recordLogin(now);
		attempts.save(new LoginAttempt(user, email, true, null, origin.ipAddress(), origin.userAgent()));
		AuthSession session = sessions.save(new AuthSession(user, UUID.randomUUID(), origin.ipAddress(),
				origin.userAgent(), now, now.plus(AuthSession.MAX_DURATION)));
		return issue(session, now, null);
	}

	/** 429 si desde la IP ya hubo 20 intentos en 15 minutos. El rechazo también queda en login_attempt. */
	@Transactional(noRollbackFor = ApiException.class)
	public void requireAttemptsAllowed(String email, RequestOrigin origin) {
		requireIpBelowLimit(email, origin, now());
	}

	/** Deja un intento fallido en login_attempt. */
	@Transactional
	public void recordFailure(AppUser user, String email, LoginFailureReason reason, RequestOrigin origin) {
		record(user, email, reason, origin);
	}

	/**
	 * Revisa la contraseña de quien ya tiene sesión, antes de algo sensible (cambiar la contraseña o el correo). Una
	 * equivocada cuenta para el bloqueo igual que al iniciar sesión: así un token robado no sirve para adivinarla.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public void verifyPassword(AppUser user, String password, RequestOrigin origin) {
		verifyPassword(user, password, origin, null);
	}

	/**
	 * Como {@link #verifyPassword(AppUser, String, RequestOrigin)}, con la sesión abierta. Si el intento fallido
	 * bloquea la cuenta, se cierra esa sesión, que quizá no es del dueño, y la respuesta es 401 con
	 * {@code session_closed} (HU-SEC-004 CA6).
	 */
	public void verifyPasswordToReauthenticate(AppUser user, UUID sessionId, String password, RequestOrigin origin) {
		verifyPassword(user, password, origin, sessionId);
	}

	private void verifyPassword(AppUser user, String password, RequestOrigin origin, UUID reauthSessionId) {
		Instant now = now();
		String hash = credentials.findById(user.getId())
			.map(LoginCredentials::getPasswordHash)
			.orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "password_not_set",
					"Tu cuenta no tiene contraseña",
					"Entras con Google. Para crear una contraseña usa \"¿Olvidaste tu contraseña?\"."));
		AccountLockout lockout = lockedCounter(user);
		if (lockout.isLocked(now)) {
			record(user, user.getEmail(), LoginFailureReason.ACCOUNT_LOCKED, origin);
			throw locked(Duration.between(now, lockout.getLockedUntil()));
		}
		if (!passwordEncoder.matches(password, hash)) {
			record(user, user.getEmail(), LoginFailureReason.BAD_PASSWORD, origin);
			if (lockout.registerFailure(now)) {
				if (reauthSessionId != null) {
					closeAfterFailedReauth(user, reauthSessionId, lockout.getLockedUntil(), now);
				}
				events.publishEvent(AccountLocked.of(user.getId(), lockout.getLockedUntil()));
			}
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_current_password",
					"La contraseña no es correcta", "Escribe la contraseña con la que entras hoy.");
		}
		lockout.reset();
	}

	private void closeAfterFailedReauth(AppUser user, UUID sessionId, Instant lockedUntil, Instant now) {
		AuthSession session = sessions.findByJti(sessionId).orElseThrow();
		revoke(session, SessionRevokeReason.REAUTH_FAILED, now);
		events.publishEvent(SessionClosedAfterFailedReauth.of(user.getId(), Devices.describe(session.getUserAgent()),
				lockedUntil));
		throw new ApiException(HttpStatus.UNAUTHORIZED, "session_closed", "Cerramos esta sesión",
				"Escribiste mal la contraseña varias veces. Por seguridad cerramos esta sesión y tu cuenta quedó "
						+ "bloqueada unos minutos.");
	}

	/** Las sesiones abiertas y sin vencer, la más nueva primero. */
	@Transactional(readOnly = true)
	public List<SessionView> openSessions(UUID userId, UUID currentSessionId) {
		Instant now = now();
		return sessions.findByAppUserAndRevokedAtIsNull(users.getReferenceById(userId))
			.stream()
			.filter(session -> session.isActive(now))
			.sorted(Comparator.comparing(AuthSession::getCreatedAt).thenComparing(AuthSession::getId).reversed())
			.map(session -> new SessionView(session.getJti(), Devices.describe(session.getUserAgent()),
					Devices.approximateIp(session.getIpAddress()), session.getCreatedAt(), session.getExpiresAt(),
					session.getJti().equals(currentSessionId)))
			.toList();
	}

	/** Cierra una sesión propia. Si no existe o es de otra persona, 404: no se revela que existe. */
	@Transactional
	public void revokeMine(UUID userId, UUID sessionId) {
		Instant now = now();
		AuthSession session = sessions.findByJti(sessionId)
			.filter(found -> found.getAppUser().getId().equals(userId))
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not_found", "No existe esa sesión",
					"No encontramos esa sesión."));
		if (session.getRevokedAt() == null) {
			revoke(session, SessionRevokeReason.LOGOUT, now);
		}
	}

	/** Cierra todas las sesiones de la persona menos la indicada (la actual). */
	@Transactional
	public void revokeOthers(UUID userId, UUID currentSessionId, SessionRevokeReason reason) {
		Instant now = now();
		for (AuthSession session : sessions.findByAppUserAndRevokedAtIsNull(users.getReferenceById(userId))) {
			if (!session.getJti().equals(currentSessionId)) {
				revoke(session, reason, now);
			}
		}
	}

	/** Cambia el token de renovación por uno nuevo y entrega un token de acceso nuevo. */
	@Transactional(noRollbackFor = ApiException.class)
	public SessionTokens refresh(String rawRefreshToken) {
		Instant now = now();
		RefreshToken token = refreshTokens.findForUpdateByTokenHash(hash(rawRefreshToken))
			.orElseThrow(SessionService::invalidRefreshToken);
		AuthSession session = token.getSession();

		if (token.isSpent()) {
			// Alguien usó un token que ya se había cambiado: puede ser robado. Se cierra toda la sesión.
			revoke(session, SessionRevokeReason.REFRESH_TOKEN_REUSE, now);
			throw invalidRefreshToken();
		}
		if (token.isExpired(now) || !session.isActive(now)
				|| !ACTIVE.equals(session.getAppUser().getStatus().getCode())) {
			throw invalidRefreshToken();
		}

		return issue(session, now, token);
	}

	/** Cierra la sesión del token de acceso. Si ya estaba cerrada, no pasa nada. */
	@Transactional
	public void logout(UUID sessionId) {
		Instant now = now();
		sessions.findByJti(sessionId).ifPresent(session -> revoke(session, SessionRevokeReason.LOGOUT, now));
	}

	/** Cierra todas las sesiones abiertas de un usuario, por ejemplo al cambiar la contraseña. */
	@Transactional
	public void revokeAll(AppUser user, SessionRevokeReason reason) {
		Instant now = now();
		for (AuthSession session : sessions.findByAppUserAndRevokedAtIsNull(user)) {
			revoke(session, reason, now);
		}
	}

	/** Emite los dos tokens. Si viene el token anterior, queda reemplazado por el nuevo. */
	private SessionTokens issue(AuthSession session, Instant now, RefreshToken previous) {
		String raw = newRefreshToken();
		Instant refreshExpires = earliest(now.plus(RefreshToken.VALIDITY), session.getExpiresAt());
		RefreshToken next = refreshTokens.save(new RefreshToken(session, hash(raw), refreshExpires));
		if (previous != null) {
			previous.replaceWith(next, now);
		}
		AppUser user = session.getAppUser();
		String access = accessTokens.issue(user.getId(), session.getJti(), userRoles.findRoleCodes(user.getId()), now);
		return new SessionTokens(access, AccessTokens.VALIDITY.toSeconds(), raw, refreshExpires);
	}

	/**
	 * Cierra la sesión y sus tokens de renovación. Su token de acceso deja de servir al confirmar la transacción, y el
	 * tiempo real cierra su conexión con el evento (ADR-006).
	 */
	private void revoke(AuthSession session, SessionRevokeReason reason, Instant now) {
		boolean wasOpen = session.getRevokedAt() == null;
		session.revoke(reason, now);
		for (RefreshToken open : refreshTokens.findBySessionAndRevokedAtIsNull(session)) {
			open.revoke(now);
		}
		openSessions.closed(session);
		if (wasOpen) {
			boolean accountDisabled = reason == SessionRevokeReason.ADMIN_ACTION
					|| reason == SessionRevokeReason.ACCOUNT_DEACTIVATED;
			events.publishEvent(new SessionRevoked(session.getAppUser().getId(), session.getJti(), accountDisabled));
		}
	}

	private void requireIpBelowLimit(String email, RequestOrigin origin, Instant now) {
		// Con IPv6 cuenta todo el /64: cambiar de dirección dentro de la misma red no da intentos nuevos (S-09)
		String network = ClientNetwork.of(origin.ipAddress());
		Instant since = now.minus(IP_WINDOW);
		if (attempts.countFromNetworkSince(network, since) >= MAX_ATTEMPTS_PER_IP) {
			Duration wait = attempts.oldestFromNetworkSince(network, since)
				.map(oldest -> Duration.between(now, oldest.plus(IP_WINDOW)))
				.orElse(IP_WINDOW);
			record(users.findByEmail(email).orElse(null), email, LoginFailureReason.IP_LIMIT_REACHED, origin);
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_attempts", "Demasiados intentos",
					"Hubo demasiados intentos desde esta conexión. Espera unos minutos.", wait);
		}
	}

	/**
	 * El contador de fallos de la cuenta, con la fila bloqueada hasta el fin de la transacción (hallazgo S-04). Así,
	 * en una ráfaga, cada intento ve los fallos de los anteriores y solo 5 contraseñas se revisan antes del bloqueo.
	 */
	private AccountLockout lockedCounter(AppUser user) {
		lockouts.createIfMissing(user.getId());
		return lockouts.findForUpdateById(user.getId()).orElseThrow();
	}

	private void record(AppUser user, String email, LoginFailureReason reason, RequestOrigin origin) {
		attempts.save(new LoginAttempt(user, email, false, reason, origin.ipAddress(), origin.userAgent()));
	}

	private String newRefreshToken() {
		byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
		random.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/**
	 * El token de renovación tiene 256 bits al azar: un SHA-256 basta para guardarlo sin que se pueda adivinar, y
	 * permite buscarlo por su hash. Las contraseñas y los códigos, que son cortos, sí van con Argon2.
	 */
	static String hash(String rawToken) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("La JVM no trae SHA-256", ex);
		}
	}

	private static Instant earliest(Instant a, Instant b) {
		return a.isBefore(b) ? a : b;
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private static ApiException invalidCredentials() {
		return new ApiException(HttpStatus.UNAUTHORIZED, "invalid_credentials", "Correo o contraseña incorrectos",
				"Revisa tu correo y tu contraseña.");
	}

	private static ApiException locked(Duration wait) {
		return new ApiException(HttpStatus.LOCKED, "account_locked", "Cuenta bloqueada por unos minutos",
				"Hubo demasiados intentos fallidos. Vuelve a intentarlo en unos minutos.", wait);
	}

	private static ApiException invalidRefreshToken() {
		return new ApiException(HttpStatus.UNAUTHORIZED, "invalid_refresh_token", "La sesión terminó",
				"Inicia sesión otra vez.");
	}

}
