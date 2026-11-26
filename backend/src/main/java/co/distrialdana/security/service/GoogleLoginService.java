package co.distrialdana.security.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.PolicyAccepted;
import co.distrialdana.security.UserRegistered;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LegalDocument;
import co.distrialdana.security.persistence.LegalDocumentRepository;
import co.distrialdana.security.persistence.LoginCredentialsRepository;
import co.distrialdana.security.persistence.LoginFailureReason;
import co.distrialdana.security.persistence.OAuthAccount;
import co.distrialdana.security.persistence.OAuthAccountRepository;
import co.distrialdana.security.persistence.OAuthProvider;
import co.distrialdana.security.persistence.PolicyAcceptance;
import co.distrialdana.security.persistence.PolicyAcceptanceRepository;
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

/**
 * Entrar con Google (HU-SEC-002 CA3, 07-api/authentication.md).
 * <ul>
 * <li>Primero se busca la cuenta vinculada al identificador de Google; si no hay, la del mismo correo, y se vincula.</li>
 * <li>Una cuenta sin activar se activa, porque Google ya verificó el correo, y pierde la contraseña: así nadie que la
 * haya registrado con un correo ajeno puede entrar después con su contraseña.</li>
 * <li>Un correo nuevo solo crea la cuenta si viene la aceptación de los documentos vigentes. Sin ella responde 403 y
 * no guarda nada (RNF-PRI-01).</li>
 * <li>El bloqueo por contraseñas fallidas no impide entrar con Google; el límite por IP sí aplica.</li>
 * </ul>
 */
@Service
public class GoogleLoginService {

	private static final String ACTIVE = "active";

	private static final String PENDING_ACTIVATION = "pending_activation";

	private static final String CUSTOMER_ROLE = "customer";

	private static final int MAX_NAME = 80;

	private final GoogleIdTokens googleTokens;

	private final OAuthAccountRepository oauthAccounts;

	private final AppUserRepository users;

	private final UserProfileRepository profiles;

	private final LoginCredentialsRepository credentials;

	private final UserStatusRepository statuses;

	private final UserStatusHistoryRepository statusHistory;

	private final RoleRepository roles;

	private final UserRoleRepository userRoles;

	private final LegalDocumentRepository legalDocuments;

	private final PolicyAcceptanceRepository acceptances;

	private final SessionService sessions;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	// Muchas dependencias porque crear la cuenta toca casi todas las tablas de security, como el registro
	GoogleLoginService(GoogleIdTokens googleTokens, OAuthAccountRepository oauthAccounts, AppUserRepository users,
			UserProfileRepository profiles, LoginCredentialsRepository credentials, UserStatusRepository statuses,
			UserStatusHistoryRepository statusHistory, RoleRepository roles, UserRoleRepository userRoles,
			LegalDocumentRepository legalDocuments, PolicyAcceptanceRepository acceptances, SessionService sessions,
			ApplicationEventPublisher events, Clock clock) {
		this.googleTokens = googleTokens;
		this.oauthAccounts = oauthAccounts;
		this.users = users;
		this.profiles = profiles;
		this.credentials = credentials;
		this.statuses = statuses;
		this.statusHistory = statusHistory;
		this.roles = roles;
		this.userRoles = userRoles;
		this.legalDocuments = legalDocuments;
		this.acceptances = acceptances;
		this.sessions = sessions;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * Inicia sesión con el token de identidad de Google. {@code acceptedDocumentIds} solo hace falta la primera vez,
	 * cuando el correo no tiene cuenta.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public SessionTokens login(String idToken, Set<Long> acceptedDocumentIds, RequestOrigin origin) {
		Instant now = now();
		GoogleIdentity google = googleTokens.verify(idToken);

		Optional<OAuthAccount> linked = oauthAccounts.findByProviderAndProviderUserId(OAuthProvider.GOOGLE,
				google.subject());
		AppUser user = linked.map(OAuthAccount::getAppUser).or(() -> users.findByEmail(google.email())).orElse(null);
		if (user == null) {
			// Sin cuenta y sin aceptar la política no se guarda nada, ni siquiera el intento
			List<LegalDocument> accepted = requireAllCurrentDocuments(acceptedDocumentIds, now);
			sessions.requireAttemptsAllowed(google.email(), origin);
			user = register(google, accepted, origin, now);
		}
		else {
			sessions.requireAttemptsAllowed(google.email(), origin);
		}

		String status = user.getStatus().getCode();
		if (PENDING_ACTIVATION.equals(status)) {
			activate(user, now);
		}
		else if (!ACTIVE.equals(status)) {
			sessions.recordFailure(user, google.email(), LoginFailureReason.ACCOUNT_INACTIVE, origin);
			throw new ApiException(HttpStatus.FORBIDDEN, "account_inactive", "La cuenta no está activa",
					"Tu cuenta está suspendida o inactiva. Comunícate con la empresa.");
		}

		OAuthAccount oauth = linked.isPresent() ? linked.get() : link(user, google);
		oauth.recordUse(google.email(), now);
		return sessions.openSession(user, google.email(), origin);
	}

	/** Vincula la cuenta de Google. Si la cuenta ya tenía otra cuenta de Google, no se reemplaza: 409. */
	private OAuthAccount link(AppUser user, GoogleIdentity google) {
		if (oauthAccounts.findByAppUserAndProvider(user, OAuthProvider.GOOGLE).isPresent()) {
			throw new ApiException(HttpStatus.CONFLICT, "google_account_mismatch",
					"Tu cuenta usa otra cuenta de Google",
					"Entra con la cuenta de Google que vinculaste antes, o con tu correo y contraseña.");
		}
		return oauthAccounts.save(new OAuthAccount(user, OAuthProvider.GOOGLE, google.subject(), google.email()));
	}

	private AppUser register(GoogleIdentity google, List<LegalDocument> accepted, RequestOrigin origin, Instant now) {
		UserStatus active = statuses.findByCode(ACTIVE).orElseThrow();
		AppUser user = users.save(new AppUser(active, UserType.CUSTOMER, google.email()));
		user.activate(active, now);
		int at = google.email().indexOf('@');
		String emailName = at > 0 ? google.email().substring(0, at) : google.email();
		profiles.save(new UserProfile(user, name(google.givenName(), emailName), name(google.familyName(), "")));
		statusHistory.save(new UserStatusHistory(user, active, null, "Se registró con Google"));
		userRoles.save(new UserRole(user, roles.findByCode(CUSTOMER_ROLE).orElseThrow(), null));
		for (LegalDocument document : accepted) {
			acceptances.save(new PolicyAcceptance(user, document, origin.ipAddress(), origin.userAgent()));
		}
		events.publishEvent(new UserRegistered(user.getId()));
		events.publishEvent(new PolicyAccepted(user.getId(), accepted.stream().map(LegalDocument::getId).toList()));
		return user;
	}

	/** Google ya verificó el correo. La contraseña que tuviera se borra: nadie demostró que fuera de esta persona. */
	private void activate(AppUser user, Instant now) {
		UserStatus active = statuses.findByCode(ACTIVE).orElseThrow();
		user.activate(active, now);
		credentials.findById(user.getId()).ifPresent(credentials::delete);
		statusHistory.save(new UserStatusHistory(user, active, null, "Activó la cuenta al entrar con Google"));
	}

	/** Hay que aceptar exactamente los documentos vigentes, como en el registro. */
	private List<LegalDocument> requireAllCurrentDocuments(Set<Long> acceptedIds, Instant now) {
		List<LegalDocument> current = legalDocuments.findCurrent(now);
		Set<Long> currentIds = current.stream().map(LegalDocument::getId).collect(Collectors.toSet());
		if (current.isEmpty() || acceptedIds == null || !currentIds.equals(acceptedIds)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "policy_acceptance_required",
					"Falta aceptar los documentos legales",
					"Para crear tu cuenta con Google hay que aceptar la política de datos y los términos vigentes.");
		}
		return current;
	}

	/** El nombre que dio Google, recortado al largo de la columna. Si no dio ninguno, el valor de respaldo. */
	private static String name(String fromGoogle, String fallback) {
		String value = fromGoogle == null || fromGoogle.isBlank() ? fallback : fromGoogle.strip();
		return value.length() > MAX_NAME ? value.substring(0, MAX_NAME) : value;
	}

	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

}
