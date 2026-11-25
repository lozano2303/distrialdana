package co.distrialdana.security.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.PolicyAccepted;
import co.distrialdana.security.UserRegistered;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.LegalDocument;
import co.distrialdana.security.persistence.LegalDocumentRepository;
import co.distrialdana.security.persistence.LoginCredentials;
import co.distrialdana.security.persistence.LoginCredentialsRepository;
import co.distrialdana.security.persistence.PolicyAcceptance;
import co.distrialdana.security.persistence.PolicyAcceptanceRepository;
import co.distrialdana.security.persistence.Role;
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
import co.distrialdana.security.persistence.VerificationCode;
import co.distrialdana.security.persistence.VerificationCodeRepository;
import co.distrialdana.security.persistence.VerificationPurpose;

/**
 * Registro y activación de la cuenta de un cliente (HU-SEC-001, 07-api/authentication.md#registro-y-activación).
 * <ul>
 * <li>Sin aceptar los documentos legales vigentes no se guarda ningún dato (RNF-PRI-01).</li>
 * <li>Si el correo ya existe, responde igual y le avisa por correo: nadie averigua qué correos están registrados.</li>
 * <li>Los códigos son de 6 dígitos, vencen a los 15 minutos, aceptan 5 intentos y se guardan solo como hash.</li>
 * </ul>
 */
@Service
public class RegistrationService {

	static final Duration CODE_VALIDITY = Duration.ofMinutes(15);

	private static final String PENDING_ACTIVATION = "pending_activation";

	private static final String ACTIVE = "active";

	private static final String CUSTOMER_ROLE = "customer";

	private static final int CODE_BOUND = 1_000_000;

	private final SecureRandom random = new SecureRandom();

	private final AppUserRepository users;

	private final UserProfileRepository profiles;

	private final LoginCredentialsRepository credentials;

	private final UserStatusRepository statuses;

	private final UserStatusHistoryRepository statusHistory;

	private final RoleRepository roles;

	private final UserRoleRepository userRoles;

	private final LegalDocumentRepository legalDocuments;

	private final PolicyAcceptanceRepository acceptances;

	private final VerificationCodeRepository codes;

	private final PasswordEncoder passwordEncoder;

	private final AccountEmailSender emails;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	// Muchas dependencias porque el registro toca casi todas las tablas de security
	RegistrationService(AppUserRepository users, UserProfileRepository profiles, LoginCredentialsRepository credentials,
			UserStatusRepository statuses, UserStatusHistoryRepository statusHistory, RoleRepository roles,
			UserRoleRepository userRoles, LegalDocumentRepository legalDocuments, PolicyAcceptanceRepository acceptances,
			VerificationCodeRepository codes, PasswordEncoder passwordEncoder, AccountEmailSender emails,
			ApplicationEventPublisher events, Clock clock) {
		this.users = users;
		this.profiles = profiles;
		this.credentials = credentials;
		this.statuses = statuses;
		this.statusHistory = statusHistory;
		this.roles = roles;
		this.userRoles = userRoles;
		this.legalDocuments = legalDocuments;
		this.acceptances = acceptances;
		this.codes = codes;
		this.passwordEncoder = passwordEncoder;
		this.emails = emails;
		this.events = events;
		this.clock = clock;
	}

	@Transactional
	public void register(RegisterCommand command, RequestOrigin origin) {
		Instant now = now();
		List<LegalDocument> accepted = requireAllCurrentDocuments(command.acceptedDocumentIds(), now);

		if (users.findByEmail(command.email()).isPresent()) {
			emails.sendAlreadyRegistered(command.email());
			return;
		}

		UserStatus pending = status(PENDING_ACTIVATION);
		AppUser user = users.save(new AppUser(pending, UserType.CUSTOMER, command.email()));
		profiles.save(new UserProfile(user, command.firstName(), command.lastName()));
		credentials.save(new LoginCredentials(user, passwordEncoder.encode(command.password())));
		statusHistory.save(new UserStatusHistory(user, pending, null, "Se registró en la web"));
		Role customer = roles.findByCode(CUSTOMER_ROLE).orElseThrow();
		userRoles.save(new UserRole(user, customer, null));
		for (LegalDocument document : accepted) {
			acceptances.save(new PolicyAcceptance(user, document, origin.ipAddress(), origin.userAgent()));
		}

		String code = issueCode(user, now, origin);
		emails.sendActivationCode(user.getEmail(), command.firstName(), code);

		events.publishEvent(new UserRegistered(user.getId()));
		events.publishEvent(new PolicyAccepted(user.getId(), accepted.stream().map(LegalDocument::getId).toList()));
	}

	/**
	 * Activa la cuenta. Un código equivocado suma un intento y ese intento se guarda aunque la respuesta sea un error;
	 * por eso no se deshace la transacción.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public void activate(String email, String code) {
		Instant now = now();
		AppUser user = users.findByEmail(email)
			.filter(found -> PENDING_ACTIVATION.equals(found.getStatus().getCode()))
			.orElseThrow(RegistrationService::invalidCode);
		VerificationCode stored = codes
			.findFirstByAppUserAndPurposeAndUsedAtIsNullOrderByCreatedAtDescIdDesc(user,
					VerificationPurpose.ACCOUNT_ACTIVATION)
			.filter(found -> found.isUsable(now))
			.orElseThrow(RegistrationService::invalidCode);

		if (!passwordEncoder.matches(code, stored.getCodeHash())) {
			stored.registerFailedAttempt();
			throw invalidCode();
		}

		stored.markUsed(now);
		UserStatus active = status(ACTIVE);
		user.activate(active, now);
		statusHistory.save(new UserStatusHistory(user, active, null, "Activó la cuenta con el código del correo"));
	}

	/** Emite un código nuevo e invalida los anteriores. Si la cuenta no existe o ya está activa, no hace nada. */
	@Transactional
	public void resendActivationCode(String email, RequestOrigin origin) {
		Instant now = now();
		Optional<AppUser> pending = users.findByEmail(email)
			.filter(found -> PENDING_ACTIVATION.equals(found.getStatus().getCode()));
		if (pending.isEmpty()) {
			return;
		}
		AppUser user = pending.get();
		String firstName = profiles.findById(user.getId()).map(UserProfile::getFirstName).orElse("");
		String code = issueCode(user, now, origin);
		emails.sendActivationCode(user.getEmail(), firstName, code);
	}

	private String issueCode(AppUser user, Instant now, RequestOrigin origin) {
		for (VerificationCode previous : codes.findByAppUserAndPurposeAndUsedAtIsNull(user,
				VerificationPurpose.ACCOUNT_ACTIVATION)) {
			previous.expire(now);
		}
		String code = "%06d".formatted(random.nextInt(CODE_BOUND));
		codes.save(new VerificationCode(user, VerificationPurpose.ACCOUNT_ACTIVATION, passwordEncoder.encode(code), null,
				now.plus(CODE_VALIDITY), origin.ipAddress()));
		return code;
	}

	/** Hay que aceptar exactamente los documentos vigentes: ni uno viejo ni que falte uno. */
	private List<LegalDocument> requireAllCurrentDocuments(Set<Long> acceptedIds, Instant now) {
		List<LegalDocument> current = legalDocuments.findCurrent(now);
		Set<Long> currentIds = current.stream().map(LegalDocument::getId).collect(Collectors.toSet());
		if (current.isEmpty() || !currentIds.equals(acceptedIds)) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "policy_acceptance_required",
					"Falta aceptar los documentos legales",
					"Para registrarte hay que aceptar la política de datos y los términos vigentes.");
		}
		return current;
	}

	/** La hora con la misma precisión que guarda PostgreSQL (microsegundos), para que las comparaciones coincidan. */
	private Instant now() {
		return clock.instant().truncatedTo(ChronoUnit.MICROS);
	}

	private UserStatus status(String code) {
		return statuses.findByCode(code).orElseThrow();
	}

	private static ApiException invalidCode() {
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_code", "El código no sirve",
				"El código no es válido o ya venció. Pide uno nuevo.");
	}

}
