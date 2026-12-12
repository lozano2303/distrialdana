package co.distrialdana.customers.service;

import java.math.BigDecimal;
import java.net.InetAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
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
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.BusinessChangeApproved;
import co.distrialdana.customers.BusinessChangeRejected;
import co.distrialdana.customers.BusinessChangeSentToCredit;
import co.distrialdana.customers.persistence.BusinessChangeStatus;
import co.distrialdana.customers.persistence.BusinessChangeType;
import co.distrialdana.customers.persistence.BusinessRegistration;
import co.distrialdana.customers.persistence.BusinessRegistrationBranch;
import co.distrialdana.customers.persistence.BusinessRegistrationRepository;
import co.distrialdana.customers.persistence.Customer;
import co.distrialdana.customers.persistence.CustomerRepository;
import co.distrialdana.customers.persistence.ErpChangeType;
import co.distrialdana.customers.service.BusinessChanges.BusinessChange;
import co.distrialdana.customers.service.ChangeViews.ChangePage;
import co.distrialdana.customers.service.ChangeViews.ChangeReviewView;
import co.distrialdana.customers.service.ChangeViews.ChangeSummaryView;
import co.distrialdana.customers.service.ChangeViews.MainInfoView;
import co.distrialdana.customers.service.CustomerLinker.ErpCustomer;
import co.distrialdana.customers.service.ErpChangeLog.Change;
import co.distrialdana.customers.service.ReviewViews.BranchView;
import co.distrialdana.customers.service.ReviewViews.PageInfo;
import co.distrialdana.locations.Municipalities;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.AuditTrail;
import tools.jackson.databind.json.JsonMapper;

/**
 * El personal revisa los cambios que piden los clientes de su negocio aprobado (HU-CUS-005 CA4, CA6 y CA7).
 * <ul>
 * <li>Uno pendiente lo revisa un asesor comercial o un administrador; una sucursal nueva en cartera, cartera o un
 * administrador.</li>
 * <li>Quien aprueba decide si el cambio va también al ERP. Uno de municipio va siempre: de ahí sale la agencia.</li>
 * <li>El nombre, el municipio y la agencia del cliente los sigue poniendo el ERP con su importación.</li>
 * </ul>
 */
@Service
public class BusinessChangeReviewService {

	private static final String ENTITY = "business_change_request";

	private static final Set<String> REVIEWERS = Set.of("sales_advisor", "admin");

	private static final Set<String> CREDIT = Set.of("billing", "admin");

	private static final List<String> BRANCH_FIELDS = List.of("address", "neighborhood", "latitude", "longitude");

	private final BusinessChanges changes;

	private final BusinessRegistrationRepository registrations;

	private final CustomerRepository customers;

	private final CustomerLinker linker;

	private final ErpChangeLog erpChanges;

	private final Municipalities municipalities;

	private final NamedParameterJdbcTemplate jdbc;

	private final AuditTrail audit;

	private final ApplicationEventPublisher events;

	private final JsonMapper json;

	BusinessChangeReviewService(BusinessChanges changes, BusinessRegistrationRepository registrations,
			CustomerRepository customers, CustomerLinker linker, ErpChangeLog erpChanges, Municipalities municipalities,
			NamedParameterJdbcTemplate jdbc, AuditTrail audit, ApplicationEventPublisher events, JsonMapper json) {
		this.changes = changes;
		this.registrations = registrations;
		this.customers = customers;
		this.linker = linker;
		this.erpChanges = erpChanges;
		this.municipalities = municipalities;
		this.jdbc = jdbc;
		this.audit = audit;
		this.events = events;
		this.json = json;
	}

	/** {@code syncErp} en la información principal y en una sucursal; el cliente o el código, en una sucursal nueva. */
	public record Approval(Boolean syncErp, UUID customerId, String erpCode) {

		public Approval {
			erpCode = erpCode == null || erpCode.isBlank() ? null : erpCode.strip();
		}

	}

	// ----- Lista y detalle -----

	private record Row(UUID id, UUID registrationId, String type, String status, String businessName, Instant createdAt,
			List<Integer> municipalityIds) {
	}

	/** Los más viejos primero. Sin {@code status}: los abiertos; a quien solo es de cartera, los que esperan su código. */
	@Transactional(readOnly = true)
	public ChangePage list(Set<String> roles, BusinessChangeStatus status, Integer agencyId, int page, int size) {
		List<String> statuses;
		if (status != null) {
			statuses = List.of(status.name());
		}
		else if (roles.stream().noneMatch(REVIEWERS::contains)) {
			statuses = List.of(BusinessChangeStatus.new_customer.name());
		}
		else {
			statuses = List.of(BusinessChangeStatus.pending.name(), BusinessChangeStatus.new_customer.name());
		}
		MapSqlParameterSource params = new MapSqlParameterSource("statuses", statuses).addValue("limit", size)
			.addValue("offset", (long) page * size);
		// El municipio de la sucursal de hoy o de la nueva; en la información principal, los de todas
		String from = """
				from (
				  select c.business_change_request_id, c.business_registration_id, c.change_type::text as change_type,
				         c.status::text as status, r.business_name, c.created_at,
				         case when c.change_type = 'new_branch' then array[c.municipality_id::int]
				              else array(select distinct b.municipality_id::int from customers.business_registration_branch b
				                         where b.business_registration_id = c.business_registration_id
				                           and (c.change_type = 'main_info'
				                                or b.business_registration_branch_id = c.business_registration_branch_id))
				         end as municipality_ids
				  from customers.business_change_request c
				  join customers.business_registration r using (business_registration_id)
				  where c.status::text in (:statuses)) q
				""";
		if (agencyId != null) {
			from += "where q.municipality_ids && cast(:served as int[])\n";
			params.addValue("served", municipalities.servedBy(agencyId).toArray(Integer[]::new));
		}
		long total = Objects.requireNonNullElse(jdbc.queryForObject("select count(*) " + from, params, Long.class), 0L);
		List<Row> rows = jdbc.query("select * " + from
				+ "order by q.created_at, q.business_change_request_id limit :limit offset :offset", params,
				(rs, n) -> new Row(rs.getObject("business_change_request_id", UUID.class),
						rs.getObject("business_registration_id", UUID.class), rs.getString("change_type"),
						rs.getString("status"), rs.getString("business_name"), rs.getTimestamp("created_at").toInstant(),
						Arrays.asList((Integer[]) rs.getArray("municipality_ids").getArray())));
		Map<Integer, Integer> agencies = municipalities
			.agencies(rows.stream().flatMap(row -> row.municipalityIds().stream()).collect(Collectors.toSet()));
		List<ChangeSummaryView> items = rows.stream()
			.map(row -> new ChangeSummaryView(row.id(), row.registrationId(), row.type(), row.status(),
					row.businessName(), agencyIds(row.municipalityIds(), agencies), row.createdAt()))
			.toList();
		return new ChangePage(items, new PageInfo(page, size, total, (total + size - 1) / size));
	}

	/** Lo de hoy al lado de lo que pide y, en una sucursal nueva, los clientes del ERP con el mismo documento. */
	@Transactional(readOnly = true)
	public ChangeReviewView review(UUID changeId) {
		BusinessChange change = changes.find(changeId).orElseThrow(BusinessChangeService::notFound);
		BusinessRegistration registration = registrations.findById(change.registrationId()).orElseThrow();
		Set<Integer> municipalityIds = ChangeViews.municipalityIds(change, registration);
		Set<Integer> all = new TreeSet<>(municipalityIds);
		if (change.branch() != null) {
			all.add(change.branch().municipalityId());
		}
		Map<Integer, Integer> agencies = municipalities.agencies(all);
		MainInfoView currentMain = null;
		BranchView currentBranch = null;
		UUID customerId = null;
		List<String> fields = List.of();
		boolean agencyChanges = false;
		List<ErpCustomer> erp = null;
		ErpCustomer suggested = null;
		switch (change.type()) {
			case main_info -> {
				currentMain = new MainInfoView(registration.getLegalName(), registration.getBusinessName());
				fields = ChangeViews.changedFields(registration, change.legalName(), change.businessName());
			}
			case branch_update -> {
				BusinessRegistrationBranch branch = ChangeViews.branchOf(registration, change.branchId());
				currentBranch = ChangeViews.branch(branch);
				customerId = branch.getCustomerId();
				fields = ChangeViews.changedFields(currentBranch, change.branch());
				agencyChanges = fields.contains("municipalityId") && customerId != null
						&& !Objects.equals(agencies.get(change.branch().municipalityId()), agencyOf(customerId));
			}
			case new_branch -> {
				erp = linker.erpCustomers(registration.getTaxId())
					.stream()
					.filter(candidate -> !linkedTo(registration, candidate.view().customerId())
							&& !linker.customerHasOtherAccount(candidate.view().customerId(), registration.getId()))
					.toList();
				suggested = CustomerLinker.suggest(change.branch(), erp);
			}
		}
		return new ChangeReviewView(change.id(), registration.getId(), change.type().name(), change.status().name(),
				registration.getBusinessName(), agencyIds(municipalityIds, agencies), change.createdAt(),
				change.version(), currentMain, ChangeViews.mainInfo(change), change.branchId(), customerId,
				currentBranch, change.branch(), fields, fields.contains("municipalityId"), agencyChanges,
				erp == null ? null : erp.stream().map(ErpCustomer::view).toList(),
				suggested == null ? null : suggested.view().customerId());
	}

	// ----- Aprobar -----

	@Transactional
	public void approve(UUID reviewerId, Set<String> roles, UUID changeId, String ifMatch, Approval approval,
			InetAddress ip) {
		BusinessChange change = lock(changeId, ifMatch);
		requireReviewer(change, roles);
		BusinessRegistration registration = registrations.findById(change.registrationId()).orElseThrow();
		Map<String, Object> before = new LinkedHashMap<>();
		Map<String, Object> after = new LinkedHashMap<>();
		Long newBranchId = null;
		Boolean syncErp = null;
		if (change.type() == BusinessChangeType.new_branch) {
			newBranchId = addBranch(registration, change, approval, after);
		}
		else {
			syncErp = approval.syncErp();
			if (syncErp == null) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "validation_failed", "Revisa los datos",
						"Di si el cambio va también al ERP (syncErp).");
			}
			after.put("syncErp", syncErp);
			if (change.type() == BusinessChangeType.main_info) {
				before.put("mainInfo", new MainInfoView(registration.getLegalName(), registration.getBusinessName()));
				after.put("mainInfo", ChangeViews.mainInfo(change));
				rename(registration, change, syncErp);
			}
			else {
				BusinessRegistrationBranch branch = ChangeViews.branchOf(registration, change.branchId());
				before.put("branch", ChangeViews.branch(branch));
				after.put("branch", change.branch());
				updateBranch(registration, branch, change.branch(), syncErp);
			}
			flush();
		}
		changes.close(changeId, BusinessChangeStatus.approved, reviewerId, null, syncErp, newBranchId);
		record(reviewerId, "approve", change, BusinessChangeStatus.approved, before, after, ip);
		events.publishEvent(BusinessChangeApproved.of(changeId, registration.getId(), registration.getUserId(),
				reviewerId, change.type().name(), change.address()));
	}

	/** La razón social y el nombre: al registro y, si va al ERP, una línea por cada cliente unido. */
	private void rename(BusinessRegistration registration, BusinessChange change, boolean syncErp) {
		List<String> changed = ChangeViews.changedFields(registration, change.legalName(), change.businessName());
		registration.rename(change.legalName(), change.businessName());
		if (!syncErp) {
			return;
		}
		for (UUID customerId : linkedCustomers(registration)) {
			List<Change> line = new ArrayList<>();
			if (changed.contains("legalName")) {
				// El maestro del ERP no trae la razón social: solo se sabe lo que ya se le mandó
				addIfDifferent(line, "legalName", erpChanges.pendingValue(customerId, "legalName").orElse(null),
						change.legalName());
			}
			if (changed.contains("businessName")) {
				addIfDifferent(line, "businessName", erpChanges.pendingValue(customerId, "businessName")
					.orElseGet(() -> customers.findById(customerId).orElseThrow().getBusinessName()),
						change.businessName());
			}
			erpChanges.add(customerId, ErpChangeType.data_update, line, registration.getId());
		}
	}

	/** La sucursal y su cliente toman los datos nuevos; el municipio del cliente lo cambia el ERP. */
	private void updateBranch(BusinessRegistration registration, BusinessRegistrationBranch branch,
			BranchView requested, boolean syncErp) {
		List<String> changed = ChangeViews.changedFields(ChangeViews.branch(branch), requested);
		boolean municipalityChanges = changed.contains("municipalityId");
		if (municipalityChanges && !syncErp) {
			throw CustomerLinker.unprocessable("erp_sync_required", "Este cambio va al ERP",
					"Cambia el municipio, y de ahí sale la agencia: tiene que ir a la lista de cambios para el ERP.");
		}
		Customer customer = customers.findById(branch.getCustomerId()).orElseThrow();
		if (syncErp) {
			List<Change> line = new ArrayList<>();
			Map<String, String> erp = values(customer.getAddress(), customer.getZone(), customer.getLatitude(),
					customer.getLongitude());
			Map<String, String> next = values(requested.address(), requested.neighborhood(), requested.latitude(),
					requested.longitude());
			for (String field : BRANCH_FIELDS) {
				if (branch.isErpSyncDeclined()) {
					// El ERP nunca supo de los datos de hoy: va la sucursal completa, sin valor anterior
					if (next.get(field) != null || changed.contains(field)) {
						line.add(new Change(field, null, next.get(field)));
					}
				}
				else if (changed.contains(field)) {
					addIfDifferent(line, field, erp.get(field), next.get(field));
				}
			}
			if (municipalityChanges) {
				Short today = customer.getMunicipalityId();
				addIfDifferent(line, "municipalityId", erpChanges.pendingValue(customer.getId(), "municipalityId")
					.orElse(today == null ? null : today.toString()), String.valueOf(requested.municipalityId()));
			}
			erpChanges.add(customer.getId(), ErpChangeType.data_update, line, registration.getId());
		}
		// Solo lo que pidió: si nunca dio el barrio, el cliente conserva el del ERP
		customer.updateContact(requested.address(),
				changed.contains("neighborhood") ? requested.neighborhood() : customer.getZone(), customer.getPhone(),
				customer.getEmail(), changed.contains("latitude") ? requested.latitude() : customer.getLatitude(),
				changed.contains("longitude") ? requested.longitude() : customer.getLongitude());
		branch.update(requested.address(), requested.neighborhood(), (short) requested.municipalityId(),
				requested.latitude(), requested.longitude(), syncErp);
	}

	/** Entra al negocio ya unida a su cliente: el que escogió el revisor o el que cartera acaba de crear en el ERP. */
	private long addBranch(BusinessRegistration registration, BusinessChange change, Approval approval,
			Map<String, Object> after) {
		if ((approval.customerId() == null) == (approval.erpCode() == null)) {
			throw CustomerLinker.unprocessable("invalid_branch_link", "Escoge un cliente o un código",
					"La sucursal lleva el cliente del ERP o el código que le dio cartera, no los dos.");
		}
		if (approval.erpCode() != null && change.status() != BusinessChangeStatus.new_customer) {
			throw CustomerLinker.unprocessable("erp_code_not_allowed", "Primero pásala a cartera",
					"El código del ERP lo anota cartera, para una sucursal que no está allá.");
		}
		if (approval.customerId() != null && linkedTo(registration, approval.customerId())) {
			throw CustomerLinker.unprocessable("duplicate_customer", "Ese cliente ya es de este negocio",
					"Ya es otra de sus sucursales. Si está deshabilitada, un administrador la puede habilitar.");
		}
		BranchView requested = change.branch();
		Customer customer = approval.customerId() != null
				? linker.existing(registration, requested, approval.customerId())
				: linker.created(registration, requested, approval.erpCode());
		BusinessRegistrationBranch branch = registration.addBranch(requested.address(), requested.neighborhood(),
				(short) requested.municipalityId(), requested.latitude(), requested.longitude());
		branch.linkTo(customer.getId());
		flush();
		after.put("branch", requested);
		after.put("branchId", branch.getId());
		after.put("customerId", customer.getId());
		return branch.getId();
	}

	// ----- Cartera y rechazo -----

	@Transactional
	public void sendToCredit(UUID reviewerId, UUID changeId, String ifMatch, InetAddress ip) {
		BusinessChange change = lock(changeId, ifMatch);
		if (change.status() != BusinessChangeStatus.pending) {
			throw alreadyReviewed();
		}
		if (change.type() != BusinessChangeType.new_branch) {
			throw CustomerLinker.unprocessable("not_a_new_branch", "No es una sucursal nueva",
					"A cartera solo pasan las sucursales que no están en el ERP.");
		}
		BusinessRegistration registration = registrations.findById(change.registrationId()).orElseThrow();
		changes.close(changeId, BusinessChangeStatus.new_customer, reviewerId, null, null, null);
		record(reviewerId, "send_to_credit", change, BusinessChangeStatus.new_customer, Map.of(), Map.of(), ip);
		events.publishEvent(BusinessChangeSentToCredit.of(changeId, registration.getId(), registration.getUserId(),
				registration.getBusinessName(), reviewerId));
	}

	@Transactional
	public void reject(UUID reviewerId, Set<String> roles, UUID changeId, String ifMatch, String note,
			InetAddress ip) {
		BusinessChange change = lock(changeId, ifMatch);
		requireReviewer(change, roles);
		BusinessRegistration registration = registrations.findById(change.registrationId()).orElseThrow();
		String reason = note.strip();
		changes.close(changeId, BusinessChangeStatus.rejected, reviewerId, reason, null, null);
		record(reviewerId, "reject", change, BusinessChangeStatus.rejected, Map.of(), Map.of("note", reason), ip);
		events.publishEvent(BusinessChangeRejected.of(changeId, registration.getId(), registration.getUserId(),
				reviewerId, change.type().name(), change.address(), reason));
	}

	// ----- Apoyo -----

	/** Bloquea el registro y vuelve a leer el cambio: si el cliente lo canceló mientras tanto, la versión ya es otra. */
	private BusinessChange lock(UUID changeId, String ifMatch) {
		changes.lockRegistration(
				changes.find(changeId).orElseThrow(BusinessChangeService::notFound).registrationId());
		BusinessChange change = changes.find(changeId).orElseThrow(BusinessChangeService::notFound);
		if (ifMatch == null || ifMatch.isBlank()) {
			throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "precondition_required", "Falta el If-Match",
					"Envía el encabezado If-Match con el ETag que devolvió GET /business-changes/{changeId}.");
		}
		String tag = ifMatch.strip();
		if (!RegistrationReviewService.tag(change.version()).equals(tag.startsWith("W/") ? tag.substring(2) : tag)) {
			throw changedMeanwhile();
		}
		return change;
	}

	private static void requireReviewer(BusinessChange change, Set<String> roles) {
		if (!change.status().isOpen()) {
			throw alreadyReviewed();
		}
		boolean pending = change.status() == BusinessChangeStatus.pending;
		if (roles.stream().noneMatch((pending ? REVIEWERS : CREDIT)::contains)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "forbidden", "No tienes permiso",
					pending ? "Los cambios pendientes los revisa un asesor comercial o un administrador."
							: "Las sucursales por crear en el ERP las revisa cartera o un administrador.");
		}
	}

	private void flush() {
		try {
			registrations.flush();
		}
		catch (ObjectOptimisticLockingFailureException ex) {
			throw changedMeanwhile();
		}
		catch (DataIntegrityViolationException ex) {
			// Otra aprobación creó un cliente con el mismo código al mismo tiempo
			throw new ApiException(HttpStatus.CONFLICT, "erp_code_taken", "Ese código ya existe",
					"Ya hay un cliente con ese código del ERP.");
		}
	}

	private void record(UUID reviewerId, String action, BusinessChange change, BusinessChangeStatus status,
			Map<String, Object> oldData, Map<String, Object> newData, InetAddress ip) {
		Map<String, Object> before = new LinkedHashMap<>();
		before.put("status", change.status().name());
		before.putAll(oldData);
		Map<String, Object> after = new LinkedHashMap<>();
		after.put("status", status.name());
		after.put("registrationId", change.registrationId());
		after.put("changeType", change.type().name());
		after.putAll(newData);
		audit.record(reviewerId, "customers", "business_change." + action, ENTITY, change.id().toString(),
				json.writeValueAsString(before), json.writeValueAsString(after), ip);
	}

	private static List<Integer> agencyIds(Collection<Integer> municipalityIds, Map<Integer, Integer> agencies) {
		return municipalityIds.stream().map(agencies::get).filter(Objects::nonNull).distinct().sorted().toList();
	}

	private Integer agencyOf(UUID customerId) {
		return jdbc.queryForObject("select agency_id::int from customers.customer where customer_id = :id",
				new MapSqlParameterSource("id", customerId), Integer.class);
	}

	private static List<UUID> linkedCustomers(BusinessRegistration registration) {
		return registration.getBranches()
			.stream()
			.map(BusinessRegistrationBranch::getCustomerId)
			.filter(Objects::nonNull)
			.toList();
	}

	private static boolean linkedTo(BusinessRegistration registration, UUID customerId) {
		return linkedCustomers(registration).contains(customerId);
	}

	private static Map<String, String> values(String address, String neighborhood, BigDecimal latitude,
			BigDecimal longitude) {
		Map<String, String> values = new LinkedHashMap<>();
		values.put("address", address);
		values.put("neighborhood", neighborhood);
		values.put("latitude", CustomerLinker.plain(latitude));
		values.put("longitude", CustomerLinker.plain(longitude));
		return values;
	}

	private static void addIfDifferent(List<Change> line, String field, String erpValue, String newValue) {
		if (!CustomerLinker.sameText(erpValue, newValue)) {
			line.add(new Change(field, erpValue, newValue));
		}
	}

	private static ApiException alreadyReviewed() {
		return BusinessChangeService.notOpen("Vuelve a cargar la lista: alguien más ya lo revisó.");
	}

	private static ApiException changedMeanwhile() {
		return new ApiException(HttpStatus.PRECONDITION_FAILED, "precondition_failed", "Alguien cambió esto",
				"El cambio se movió mientras lo revisabas. Vuelve a cargarlo.");
	}

}
