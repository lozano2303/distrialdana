package co.distrialdana.customers.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.BusinessRegistrationSubmitted;
import co.distrialdana.customers.QuickReviewRequested;
import co.distrialdana.customers.persistence.BusinessRegistration;
import co.distrialdana.customers.persistence.BusinessRegistrationBranch;
import co.distrialdana.customers.persistence.BusinessRegistrationRepository;
import co.distrialdana.customers.persistence.RegistrationStatus;
import co.distrialdana.customers.service.RegistrationViews.MyRegistrationView;
import co.distrialdana.locations.Municipalities;
import co.distrialdana.platform.ApiException;
import co.distrialdana.platform.RateLimit;
import co.distrialdana.platform.RateLimiter;

/**
 * El cliente registra su negocio desde cero y pide la verificación rápida (HU-CUS-002 CA1 a CA4, Q-017).
 * <ul>
 * <li>Nada de lo que responde depende del ERP: escribir un documento no revela si existe ni si ya tiene cuenta.</li>
 * <li>Una cuenta tiene un solo registro abierto (pendiente, en cartera o aprobado).</li>
 * <li>La verificación rápida se marca y se avisa una sola vez, aunque llegue dos veces a la vez.</li>
 * </ul>
 */
@Service
public class BusinessRegistrationService {

	/** Envíos y verificaciones rápidas por cuenta: alcanza para corregir y reintentar, no para abusar. */
	static final RateLimit PER_USER = new RateLimit("business-registration-user", 10, Duration.ofHours(1));

	private final BusinessRegistrationRepository registrations;

	private final BusinessChanges changes;

	private final Municipalities municipalities;

	private final RateLimiter limiter;

	private final ApplicationEventPublisher events;

	private final NamedParameterJdbcTemplate jdbc;

	private final Clock clock;

	BusinessRegistrationService(BusinessRegistrationRepository registrations, BusinessChanges changes,
			Municipalities municipalities, RateLimiter limiter, ApplicationEventPublisher events, NamedParameterJdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.registrations = registrations;
		this.changes = changes;
		this.municipalities = municipalities;
		this.limiter = limiter;
		this.events = events;
		this.clock = clock;
	}

	/** Lo que escribe el cliente, ya validado en su forma por la capa web. */
	public record RegistrationInput(String documentType, String taxId, String legalName, String businessName,
			String phone, String email, List<BranchInput> branches) {

		public RegistrationInput {
			branches = List.copyOf(branches);
		}

	}

	public record BranchInput(String address, String neighborhood, int municipalityId, BigDecimal latitude,
			BigDecimal longitude) {
	}

	@Transactional
	public MyRegistrationView submit(UUID userId, RegistrationInput input) {
		limiter.check(PER_USER, userId.toString());
		if (registrations.hasOpen(userId)) {
			throw alreadyOpen();
		}
		Set<Integer> municipalityIds = input.branches()
			.stream()
			.map(BranchInput::municipalityId)
			.collect(Collectors.toCollection(TreeSet::new));
		Set<Integer> unknown = municipalities.unknown(municipalityIds);
		if (!unknown.isEmpty()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "unknown_municipality", "Ese municipio no existe",
					"No existe el municipio "
							+ unknown.stream().map(String::valueOf).collect(Collectors.joining(", ")) + ".");
		}

		BusinessRegistration registration = new BusinessRegistration(userId, input.documentType().strip(),
				input.taxId().strip(), input.legalName().strip(), input.businessName().strip(), input.phone().strip(),
				input.email().strip());
		input.branches()
			.forEach(branch -> registration.addBranch(branch.address().strip(), blankToNull(branch.neighborhood()),
					(short) branch.municipalityId(), branch.latitude(), branch.longitude()));
		try {
			registrations.saveAndFlush(registration);
		}
		catch (DataIntegrityViolationException ex) {
			// Otro envío de la misma cuenta ganó la carrera: el índice único parcial lo detuvo
			throw alreadyOpen();
		}
		events.publishEvent(BusinessRegistrationSubmitted.of(registration.getId(), userId,
				registration.getBusinessName(), municipalityIds));
		return RegistrationViews.mine(registration, Map.of(), List.of());
	}

	@Transactional(readOnly = true)
	public MyRegistrationView mine(UUID userId) {
		BusinessRegistration registration = latest(userId);
		if (registration.getStatus() != RegistrationStatus.approved) {
			return RegistrationViews.mine(registration, Map.of(), List.of());
		}
		return RegistrationViews.mine(registration,
				states(registration.getBranches().stream().map(BusinessRegistrationBranch::getCustomerId).toList()),
				changes.visibleToOwner(registration.getId()).stream().map(ChangeViews::mine).toList());
	}

	/** La agencia de cada cliente unido y si puede reservar: activo y sin reservas suspendidas (CA10). */
	private Map<UUID, RegistrationViews.CustomerState> states(List<UUID> customerIds) {
		Map<UUID, RegistrationViews.CustomerState> states = new HashMap<>();
		List<UUID> ids = customerIds.stream().filter(Objects::nonNull).toList();
		if (ids.isEmpty()) {
			return states;
		}
		jdbc.query("""
				select c.customer_id, c.agency_id, c.is_active
				       and not exists (select 1 from customers.customer_reservation_suspension x
				                       where x.customer_id = c.customer_id and x.lifted_at is null) as can_reserve
				from customers.customer c where c.customer_id in (:ids)""", new MapSqlParameterSource("ids", ids),
				row -> {
					states.put(row.getObject("customer_id", UUID.class),
							new RegistrationViews.CustomerState(row.getInt("agency_id"), row.getBoolean("can_reserve")));
				});
		return states;
	}

	@Transactional
	public void requestQuickReview(UUID userId) {
		limiter.check(PER_USER, userId.toString());
		BusinessRegistration registration = latest(userId);
		if (!registration.getStatus().isAwaitingReview()) {
			throw new ApiException(HttpStatus.CONFLICT, "registration_not_pending", "Tu registro ya fue revisado",
					"La verificación rápida es solo para un registro que está en revisión.");
		}
		// Antes del update: el update limpia la sesión y las sucursales ya no se podrían leer
		Set<Integer> municipalityIds = registration.getBranches()
			.stream()
			.map(branch -> (int) branch.getMunicipalityId())
			.collect(Collectors.toCollection(TreeSet::new));
		String businessName = registration.getBusinessName();
		if (registrations.markQuickReview(registration.getId(), clock.instant()) == 1) {
			events.publishEvent(QuickReviewRequested.of(registration.getId(), userId, businessName, municipalityIds));
		}
	}

	private BusinessRegistration latest(UUID userId) {
		return registrations.findFirstByUserIdOrderByCreatedAtDesc(userId)
			.orElseThrow(BusinessRegistrationService::notRegistered);
	}

	static ApiException notRegistered() {
		return new ApiException(HttpStatus.NOT_FOUND, "registration_not_found", "Todavía no has registrado tu negocio",
				"Llena los datos de tu negocio en Mi negocio.");
	}

	private static ApiException alreadyOpen() {
		return new ApiException(HttpStatus.CONFLICT, "registration_open", "Ya registraste tu negocio",
				"Tu registro está en revisión o ya fue aprobado.");
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

}
