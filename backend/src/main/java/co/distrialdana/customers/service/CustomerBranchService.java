package co.distrialdana.customers.service;

import java.net.InetAddress;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.BusinessBranchDisabled;
import co.distrialdana.customers.BusinessBranchEnabled;
import co.distrialdana.customers.persistence.ErpChangeType;
import co.distrialdana.customers.service.ErpChangeLog.Change;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.AuditTrail;
import tools.jackson.databind.json.JsonMapper;

/**
 * Un administrador deshabilita la sucursal que cerró, o la vuelve a habilitar (HU-CUS-007).
 * <ul>
 * <li>La sucursal no se borra y sigue unida a su cliente del ERP; la cuenta y las otras sucursales siguen igual.</li>
 * <li>El estado del cliente en el ERP no cambia aquí: si se pide, pasa a la lista de cambios que carga cartera.</li>
 * </ul>
 */
@Service
public class CustomerBranchService {

	private static final String ENTITY = "business_registration_branch";

	private final NamedParameterJdbcTemplate jdbc;

	private final ErpChangeLog erpChanges;

	private final BusinessChanges changes;

	private final AuditTrail audit;

	private final ApplicationEventPublisher events;

	private final JsonMapper json;

	private final Clock clock;

	CustomerBranchService(NamedParameterJdbcTemplate jdbc, ErpChangeLog erpChanges, BusinessChanges changes,
			AuditTrail audit, ApplicationEventPublisher events, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.erpChanges = erpChanges;
		this.changes = changes;
		this.audit = audit;
		this.events = events;
		this.json = json;
		this.clock = clock;
	}

	/** La sucursal del registro aprobado que está unida a ese cliente del ERP. */
	private record Branch(long id, UUID registrationId, UUID userId, String address, String disabledReason,
			boolean customerActive) {

		boolean disabled() {
			return disabledReason != null;
		}

	}

	@Transactional
	public void disable(UUID adminId, UUID customerId, String reason, boolean syncErp, InetAddress ip) {
		Branch branch = lock(customerId);
		if (branch.disabled()) {
			throw unchanged("Esa sucursal ya está deshabilitada.");
		}
		String note = reason.strip();
		jdbc.update("""
				update customers.business_registration_branch
				set disabled_at = :now, disabled_by = :adminId, disabled_reason = :reason, updated_at = :now
				where business_registration_branch_id = :id""", params(branch).addValue("adminId", adminId)
			.addValue("reason", note));
		changes.cancelOpenOfBranch(branch.id());
		record(branch, customerId, adminId, "disable", note, syncErp, ip);
		events.publishEvent(
				BusinessBranchDisabled.of(branch.registrationId(), branch.userId(), adminId, branch.address(), note));
	}

	@Transactional
	public void enable(UUID adminId, UUID customerId, String reason, boolean syncErp, InetAddress ip) {
		Branch branch = lock(customerId);
		if (!branch.disabled()) {
			throw unchanged("Esa sucursal ya está habilitada.");
		}
		jdbc.update("""
				update customers.business_registration_branch
				set disabled_at = null, disabled_by = null, disabled_reason = null, updated_at = :now
				where business_registration_branch_id = :id""", params(branch));
		record(branch, customerId, adminId, "enable", reason.strip(), syncErp, ip);
		events.publishEvent(
				BusinessBranchEnabled.of(branch.registrationId(), branch.userId(), adminId, branch.address()));
	}

	/** Con la fila bloqueada: dos administradores a la vez no dejan dos avisos ni pierden el primer motivo. */
	private Branch lock(UUID customerId) {
		// Primero el registro, como los cambios del negocio: así ninguno espera al otro para siempre
		jdbc.query("""
				select 1 from customers.business_registration where status = 'approved' and business_registration_id in (
				  select business_registration_id from customers.business_registration_branch
				  where customer_id = :customerId)
				for update""", new MapSqlParameterSource("customerId", customerId), (rs, n) -> 1);
		List<Branch> branches = jdbc.query("""
				select b.business_registration_branch_id, b.business_registration_id, r.app_user_id, b.address,
				       b.disabled_reason, c.is_active
				from customers.business_registration_branch b
				join customers.business_registration r using (business_registration_id)
				join customers.customer c using (customer_id)
				where b.customer_id = :customerId and r.status = 'approved'
				for update of b""", new MapSqlParameterSource("customerId", customerId),
				(rs, n) -> new Branch(rs.getLong("business_registration_branch_id"),
						rs.getObject("business_registration_id", UUID.class), rs.getObject("app_user_id", UUID.class),
						rs.getString("address"), rs.getString("disabled_reason"), rs.getBoolean("is_active")));
		if (!branches.isEmpty()) {
			return branches.getFirst();
		}
		boolean exists = Boolean.TRUE.equals(
				jdbc.queryForObject("select exists (select 1 from customers.customer where customer_id = :customerId)",
						new MapSqlParameterSource("customerId", customerId), Boolean.class));
		throw exists
				? new ApiException(HttpStatus.NOT_FOUND, "branch_not_found", "Este cliente no tiene cuenta",
						"El cliente no está unido a un negocio aprobado: no hay una sucursal que cambiar.")
				: new ApiException(HttpStatus.NOT_FOUND, "customer_not_found", "No encontramos el cliente",
						"El cliente no existe.");
	}

	private MapSqlParameterSource params(Branch branch) {
		return new MapSqlParameterSource("id", branch.id()).addValue("now", Timestamp.from(clock.instant()));
	}

	/** La línea para el ERP, si se pidió y cambia algo allá, y la auditoría. */
	private void record(Branch branch, UUID customerId, UUID adminId, String action, String reason, boolean syncErp,
			InetAddress ip) {
		boolean enabled = action.equals("enable");
		boolean inErp = erpChanges.pendingValue(customerId, "active")
			.map(Boolean::valueOf)
			.orElse(branch.customerActive());
		if (syncErp && inErp != enabled) {
			erpChanges.add(customerId, ErpChangeType.data_update,
					List.of(new Change("active", String.valueOf(inErp), String.valueOf(enabled))),
					branch.registrationId());
		}
		Map<String, Object> after = new LinkedHashMap<>();
		after.put("disabled", !enabled);
		after.put("reason", reason);
		after.put("syncErp", syncErp);
		after.put("customerId", customerId.toString());
		audit.record(adminId, "customers", ENTITY + "." + action, ENTITY, String.valueOf(branch.id()),
				json.writeValueAsString(Map.of("disabled", enabled)), json.writeValueAsString(after), ip);
	}

	private static ApiException unchanged(String detail) {
		return new ApiException(HttpStatus.CONFLICT, "branch_status_unchanged", "No cambió nada", detail);
	}

}
