package co.distrialdana.customers.service;

import java.net.InetAddress;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.BusinessRegistrationApproved;
import co.distrialdana.customers.BusinessRegistrationRejected;
import co.distrialdana.customers.NewCustomerSentToCredit;
import co.distrialdana.customers.persistence.BusinessRegistration;
import co.distrialdana.customers.persistence.BusinessRegistrationBranch;
import co.distrialdana.customers.persistence.BusinessRegistrationRepository;
import co.distrialdana.customers.persistence.Customer;
import co.distrialdana.customers.persistence.RegistrationStatus;
import co.distrialdana.customers.service.CustomerLinker.ErpCustomer;
import co.distrialdana.customers.service.ErpChangeLog.Change;
import co.distrialdana.customers.service.ReviewViews.BranchReviewView;
import co.distrialdana.customers.service.ReviewViews.BranchView;
import co.distrialdana.customers.service.ReviewViews.PageInfo;
import co.distrialdana.customers.service.ReviewViews.RegistrationPage;
import co.distrialdana.customers.service.ReviewViews.RegistrationSummaryView;
import co.distrialdana.customers.service.ReviewViews.ReviewView;
import co.distrialdana.locations.Municipalities;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.AuditTrail;
import tools.jackson.databind.json.JsonMapper;

/**
 * El personal cruza el registro con el ERP por dentro y lo aprueba con un solo botón, lo pasa a cartera o lo rechaza
 * (HU-CUS-002 CA5 a CA7 y CA9, Q-017).
 * <ul>
 * <li>Un registro pendiente lo revisa un asesor comercial o un administrador; uno en cartera, cartera
 * ({@code billing}) o un administrador.</li>
 * <li>Un documento tiene una sola cuenta aprobada, y un cliente del ERP es de una sola cuenta.</li>
 * <li>Al aprobar, los datos del registro mandan en dirección, barrio, teléfono, correo y ubicación; lo que cambió queda en la
 * lista de cambios para el ERP. El código, el estado y la agencia siguen siendo del ERP.</li>
 * </ul>
 */
@Service
public class RegistrationReviewService {

	private static final String MODULE = "customers";

	private static final String ENTITY = "business_registration";

	private static final Set<String> REVIEWERS = Set.of("sales_advisor", "admin");

	private static final Set<String> CREDIT = Set.of("billing", "admin");

	private final BusinessRegistrationRepository registrations;

	private final CustomerLinker linker;

	private final BusinessChanges changes;

	private final NamedParameterJdbcTemplate jdbc;

	private final Municipalities municipalities;

	private final AuditTrail audit;

	private final ApplicationEventPublisher events;

	private final JsonMapper json;

	private final Clock clock;

	RegistrationReviewService(BusinessRegistrationRepository registrations, CustomerLinker linker,
			BusinessChanges changes, NamedParameterJdbcTemplate jdbc, Municipalities municipalities,
			AuditTrail audit, ApplicationEventPublisher events, JsonMapper json, Clock clock) {
		this.registrations = registrations;
		this.linker = linker;
		this.changes = changes;
		this.jdbc = jdbc;
		this.municipalities = municipalities;
		this.audit = audit;
		this.events = events;
		this.json = json;
		this.clock = clock;
	}

	/** Cómo une el revisor una sucursal: con un cliente que ya está en el ERP o con el código que le dio cartera. */
	public record BranchLink(long branchId, UUID customerId, String erpCode) {
	}

	// ----- Lista -----

	/**
	 * Las verificaciones rápidas primero, luego las más viejas. Sin {@code status}: lo que espera revisión; a quien solo
	 * es de cartera, los clientes nuevos.
	 */
	@Transactional(readOnly = true)
	public RegistrationPage list(Set<String> roles, String status, Integer agencyId, int page, int size) {
		List<String> statuses;
		if (status != null) {
			statuses = List.of(status);
		}
		else if (roles.stream().noneMatch(REVIEWERS::contains)) {
			statuses = List.of(RegistrationStatus.new_customer.name());
		}
		else {
			statuses = List.of(RegistrationStatus.pending.name(), RegistrationStatus.new_customer.name());
		}
		MapSqlParameterSource params = new MapSqlParameterSource("statuses", statuses)
			.addValue("limit", size)
			.addValue("offset", (long) page * size);
		String where = "r.status::text in (:statuses)";
		if (agencyId != null) {
			Set<Integer> served = municipalities.servedBy(agencyId);
			if (served.isEmpty()) {
				return new RegistrationPage(List.of(), new PageInfo(page, size, 0, 0));
			}
			where += """
					 and exists (select 1 from customers.business_registration_branch b
					             where b.business_registration_id = r.business_registration_id
					               and b.municipality_id in (:served))""";
			params.addValue("served", served);
		}
		Long total = Objects.requireNonNullElse(jdbc.queryForObject(
				"select count(*) from customers.business_registration r where " + where, params, Long.class), 0L);
		record Row(RegistrationSummaryView view, Set<Integer> municipalityIds) {
		}
		List<Row> rows = jdbc.query("""
				select r.business_registration_id, r.status::text as status, r.business_name,
				       r.quick_review_requested_at is not null as quick, r.created_at,
				       exists (select 1 from customers.customer c
				               where customers.document_key(c.tax_id) = customers.document_key(r.tax_id)) as erp_match,
				       array(select distinct b.municipality_id::int from customers.business_registration_branch b
				             where b.business_registration_id = r.business_registration_id) as municipality_ids
				from customers.business_registration r
				where\s""" + where + """

				order by r.quick_review_requested_at asc nulls last, r.created_at asc, r.business_registration_id
				limit :limit offset :offset""", params,
				(rs, n) -> new Row(new RegistrationSummaryView(rs.getObject("business_registration_id", UUID.class),
						rs.getString("status"), rs.getString("business_name"), List.of(), rs.getBoolean("quick"),
						rs.getBoolean("erp_match"), rs.getTimestamp("created_at").toInstant()),
						new TreeSet<>(Arrays.asList((Integer[]) rs.getArray("municipality_ids").getArray()))));
		Map<Integer, Integer> agencies = municipalities
			.agencies(rows.stream().flatMap(row -> row.municipalityIds().stream()).collect(Collectors.toSet()));
		List<RegistrationSummaryView> items = rows.stream().map(row -> {
			RegistrationSummaryView view = row.view();
			List<Integer> agencyIds = row.municipalityIds()
				.stream()
				.map(agencies::get)
				.filter(Objects::nonNull)
				.distinct()
				.sorted()
				.toList();
			return new RegistrationSummaryView(view.registrationId(), view.status(), view.businessName(), agencyIds,
					view.quickReviewRequested(), view.hasErpMatch(), view.createdAt());
		}).toList();
		return new RegistrationPage(items, new PageInfo(page, size, total, (total + size - 1) / size));
	}

	// ----- Detalle -----

	/** El registro al lado de los clientes del ERP con el mismo documento (CA5). */
	@Transactional(readOnly = true)
	public ReviewView review(UUID registrationId) {
		BusinessRegistration registration = find(registrationId);
		List<ErpCustomer> erp = linker.erpCustomers(registration.getTaxId());
		List<BranchReviewView> branchReviews = registration.getBranches().stream().map(branch -> {
			ErpCustomer suggested = CustomerLinker.suggest(view(branch), erp);
			return new BranchReviewView(branch.getId(), view(branch),
					suggested == null ? null : suggested.view().customerId(),
					suggested == null ? List.of()
							: CustomerLinker.changes(registration, view(branch), suggested)
								.stream()
								.map(Change::field)
								.toList());
		}).toList();
		return new ReviewView(registration.getId(), registration.getStatus().name(), registration.getVersion(),
				registration.getDocumentType(), registration.getTaxId(), registration.getLegalName(),
				registration.getBusinessName(), registration.getPhone(), registration.getEmail(),
				registration.getBranches().stream().map(RegistrationReviewService::view).toList(),
				registration.getQuickReviewRequestedAt() != null, documentHasApprovedAccount(registration),
				erp.stream().map(ErpCustomer::view).toList(), branchReviews, registration.getCreatedAt());
	}

	/** El ETag del registro: cambia con cada revisión. */
	public static String tag(int version) {
		return "\"" + version + "\"";
	}

	// ----- Aprobar -----

	/** El botón "Aprobar" (CA6 y CA7). */
	@Transactional
	public void approve(UUID reviewerId, Set<String> roles, UUID registrationId, String ifMatch,
			List<BranchLink> links, InetAddress ip) {
		BusinessRegistration registration = find(registrationId);
		requireMatch(registration, ifMatch);
		RegistrationStatus before = registration.getStatus();
		requireReviewer(registration, roles);

		Map<Long, BusinessRegistrationBranch> branches = registration.getBranches()
			.stream()
			.collect(Collectors.toMap(BusinessRegistrationBranch::getId, Function.identity()));
		Set<Long> linked = links.stream().map(BranchLink::branchId).collect(Collectors.toSet());
		if (linked.size() != links.size() || !linked.equals(branches.keySet())) {
			throw CustomerLinker.unprocessable("branches_mismatch", "Faltan sucursales o sobran",
					"Une cada sucursal del registro a un cliente, una sola vez.");
		}
		Set<UUID> customerIds = new HashSet<>();
		for (BranchLink link : links) {
			if ((link.customerId() == null) == (link.erpCode() == null || link.erpCode().isBlank())) {
				throw CustomerLinker.unprocessable("invalid_branch_link", "Escoge un cliente o un código",
						"Cada sucursal lleva el cliente del ERP o el código que le dio cartera, no los dos.");
			}
			if (link.erpCode() != null && before != RegistrationStatus.new_customer) {
				throw CustomerLinker.unprocessable("erp_code_not_allowed", "Primero pásalo a cartera",
						"El código del ERP lo anota cartera, para un cliente nuevo.");
			}
			if (link.customerId() != null && !customerIds.add(link.customerId())) {
				throw CustomerLinker.unprocessable("duplicate_customer", "Un cliente repetido",
						"Cada sucursal es un cliente distinto del ERP.");
			}
		}
		if (documentHasApprovedAccount(registration)) {
			throw documentTaken();
		}

		List<Map<String, Object>> auditBranches = new ArrayList<>();
		for (BranchLink link : links) {
			BusinessRegistrationBranch branch = branches.get(link.branchId());
			Customer customer = link.customerId() != null ? linker.existing(registration, view(branch), link.customerId())
					: linker.created(registration, view(branch), link.erpCode().strip());
			branch.linkTo(customer.getId());
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put("branchId", branch.getId());
			entry.put("customerId", customer.getId().toString());
			auditBranches.add(entry);
		}
		registration.approve(reviewerId, clock.instant());
		try {
			registrations.saveAndFlush(registration);
		}
		catch (DataIntegrityViolationException ex) {
			// Otra cuenta con el mismo documento se aprobó al mismo tiempo: el índice único parcial lo detuvo
			throw documentTaken();
		}
		catch (ObjectOptimisticLockingFailureException ex) {
			throw changedMeanwhile();
		}
		audit.record(reviewerId, MODULE, ENTITY + ".approve", ENTITY, registrationId.toString(),
				toJson(Map.of("status", before.name())),
				toJson(Map.of("status", RegistrationStatus.approved.name(), "branches", auditBranches)), ip);
		events.publishEvent(BusinessRegistrationApproved.of(registrationId, registration.getUserId(), reviewerId,
				registration.getBusinessName()));
	}

	// ----- Cartera y rechazo -----

	/** El negocio no está en el ERP: pasa a cartera (CA7). */
	@Transactional
	public void sendToCredit(UUID reviewerId, UUID registrationId, String ifMatch, InetAddress ip) {
		BusinessRegistration registration = find(registrationId);
		requireMatch(registration, ifMatch);
		if (registration.getStatus() != RegistrationStatus.pending) {
			throw notPending();
		}
		registration.sendToCredit();
		flush(registration);
		audit.record(reviewerId, MODULE, ENTITY + ".send_to_credit", ENTITY, registrationId.toString(),
				toJson(Map.of("status", RegistrationStatus.pending.name())),
				toJson(Map.of("status", RegistrationStatus.new_customer.name())), ip);
		events.publishEvent(NewCustomerSentToCredit.of(registrationId, registration.getUserId(),
				registration.getBusinessName(), reviewerId));
	}

	/** Rechaza con un motivo, o retira uno aprobado (CA9). Uno ya rechazado o retirado se deja como está. */
	@Transactional
	public void reject(UUID reviewerId, UUID registrationId, String ifMatch, String note, InetAddress ip) {
		BusinessRegistration registration = find(registrationId);
		requireMatch(registration, ifMatch);
		RegistrationStatus before = registration.getStatus();
		if (before == RegistrationStatus.rejected || before == RegistrationStatus.revoked) {
			return;
		}
		registration.reject(reviewerId, clock.instant(), note.strip());
		flush(registration);
		// El update de arriba ya bloqueó el registro: ningún cambio nuevo se cuela
		changes.cancelOpen(registrationId);
		audit.record(reviewerId, MODULE, ENTITY + ".reject", ENTITY, registrationId.toString(),
				toJson(Map.of("status", before.name())),
				toJson(Map.of("status", registration.getStatus().name(), "note", note.strip())), ip);
		events.publishEvent(BusinessRegistrationRejected.of(registrationId, registration.getUserId(), reviewerId,
				registration.getBusinessName(), note.strip(), before == RegistrationStatus.approved));
	}

	// ----- Apoyo -----

	private BusinessRegistration find(UUID registrationId) {
		return registrations.findById(registrationId)
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "registration_not_found",
					"Ese registro no existe", "No hay un registro del negocio con ese identificador."));
	}

	private static void requireMatch(BusinessRegistration registration, String ifMatch) {
		if (ifMatch == null || ifMatch.isBlank()) {
			throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "precondition_required", "Falta el If-Match",
					"Envía el encabezado If-Match con el ETag que devolvió GET /business-registrations/{registrationId}.");
		}
		String tag = ifMatch.strip();
		if (tag.startsWith("W/")) {
			tag = tag.substring(2);
		}
		if (!tag(registration.getVersion()).equals(tag)) {
			throw changedMeanwhile();
		}
	}

	private static void requireReviewer(BusinessRegistration registration, Set<String> roles) {
		Set<String> allowed = switch (registration.getStatus()) {
			case pending -> REVIEWERS;
			case new_customer -> CREDIT;
			default -> throw notPending();
		};
		if (roles.stream().noneMatch(allowed::contains)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "No tienes permiso",
					registration.getStatus() == RegistrationStatus.pending
							? "Los registros pendientes los aprueba un asesor comercial o un administrador."
							: "Los clientes nuevos los aprueba cartera o un administrador.");
		}
	}

	private void flush(BusinessRegistration registration) {
		try {
			registrations.saveAndFlush(registration);
		}
		catch (ObjectOptimisticLockingFailureException ex) {
			throw changedMeanwhile();
		}
	}

	private boolean documentHasApprovedAccount(BusinessRegistration registration) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				select exists (select 1 from customers.business_registration
				               where status = 'approved' and business_registration_id <> :id
				                 and customers.document_key(tax_id) = customers.document_key(:taxId))""",
				new MapSqlParameterSource("id", registration.getId()).addValue("taxId", registration.getTaxId()),
				Boolean.class));
	}

	private static BranchView view(BusinessRegistrationBranch branch) {
		return new BranchView(branch.getAddress(), branch.getNeighborhood(), branch.getMunicipalityId(),
				branch.getLatitude(), branch.getLongitude());
	}

	private String toJson(Object value) {
		return json.writeValueAsString(value);
	}

	private static ApiException notPending() {
		return new ApiException(HttpStatus.CONFLICT, "registration_not_pending", "Ese registro ya fue revisado",
				"Vuelve a cargar la lista: alguien más ya lo revisó.");
	}

	private static ApiException documentTaken() {
		return new ApiException(HttpStatus.CONFLICT, "document_has_account", "Ese documento ya tiene cuenta",
				"Otra cuenta con el mismo documento ya está aprobada. Rechaza este registro con el motivo.");
	}

	private static ApiException changedMeanwhile() {
		return new ApiException(HttpStatus.PRECONDITION_FAILED, "precondition_failed", "Alguien cambió este registro",
				"El registro cambió mientras lo revisabas. Vuelve a cargarlo.");
	}

}
