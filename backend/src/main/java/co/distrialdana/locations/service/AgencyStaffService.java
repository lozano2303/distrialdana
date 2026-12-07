package co.distrialdana.locations.service;

import java.net.InetAddress;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.locations.persistence.Agency;
import co.distrialdana.locations.persistence.AgencyRepository;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.Accounts;
import co.distrialdana.security.Accounts.StaffMember;
import co.distrialdana.security.AuditTrail;
import tools.jackson.databind.json.JsonMapper;

/**
 * El administrador asigna quién trabaja en cada agencia (Q-054). Cada persona está en una sola: si estaba en otra, pasa
 * a esta. Solo entran cuentas internas y activas, y una agencia inactiva no tiene personal.
 */
@Service
public class AgencyStaffService {

	private static final String MODULE = "locations";

	private final AgencyRepository agencies;

	private final NamedParameterJdbcTemplate jdbc;

	private final Accounts accounts;

	private final AuditTrail audit;

	private final JsonMapper json;

	AgencyStaffService(AgencyRepository agencies, NamedParameterJdbcTemplate jdbc, Accounts accounts, AuditTrail audit,
			JsonMapper json) {
		this.agencies = agencies;
		this.jdbc = jdbc;
		this.accounts = accounts;
		this.audit = audit;
		this.json = json;
	}

	/** El personal activo de la agencia, por correo. */
	@Transactional(readOnly = true)
	public List<StaffMember> staff(int agencyId) {
		if (agencyId < 1 || agencyId > Short.MAX_VALUE || !agencies.existsById((short) agencyId)) {
			throw notFound();
		}
		return accounts.staff(members(agencyId));
	}

	/** Reemplaza el personal: los que no vienen quedan sin agencia; los que estaban en otra pasan a esta. */
	@Transactional
	public void replace(UUID adminId, int agencyId, Collection<UUID> userIds, InetAddress ip) {
		if (agencyId < 1 || agencyId > Short.MAX_VALUE) {
			throw notFound();
		}
		Agency agency = agencies.lockById((short) agencyId).orElseThrow(AgencyStaffService::notFound);
		Set<UUID> wanted = new TreeSet<>(userIds);
		if (!agency.isActive() && !wanted.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "agency_inactive", "La agencia está inactiva",
					"Actívala antes de asignarle personal.");
		}
		Set<UUID> unknown = new TreeSet<>(wanted);
		accounts.staff(wanted).forEach(member -> unknown.remove(member.userId()));
		if (!unknown.isEmpty()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "unknown_user", "Esa cuenta no es del personal",
					"Solo entran cuentas internas y activas. No sirven: " + unknown + ".");
		}

		Set<UUID> before = members(agencyId);
		if (before.equals(wanted)) {
			return;
		}
		MapSqlParameterSource params = new MapSqlParameterSource("agencyId", agencyId).addValue("adminId", adminId)
			.addValue("wanted", wanted.isEmpty() ? List.of(new UUID(0, 0)) : wanted);
		jdbc.update("delete from locations.agency_staff where agency_id = :agencyId and app_user_id not in (:wanted)",
				params);
		if (!wanted.isEmpty()) {
			// Una persona en una sola agencia: si estaba en otra, pasa a esta
			jdbc.update("""
					insert into locations.agency_staff (app_user_id, agency_id, updated_by)
					select id, :agencyId, :adminId from unnest(cast(:ids as uuid[])) as id
					on conflict (app_user_id) do update set agency_id = excluded.agency_id, updated_by = excluded.updated_by
					""", new MapSqlParameterSource(params.getValues()).addValue("ids", wanted.toArray(UUID[]::new)));
		}
		audit.record(adminId, MODULE, "agency_staff.update", "agency", Integer.toString(agencyId),
				json.writeValueAsString(Map.of("userIds", before)), json.writeValueAsString(Map.of("userIds", wanted)),
				ip);
	}

	private Set<UUID> members(int agencyId) {
		return new TreeSet<>(jdbc.queryForList("select app_user_id from locations.agency_staff where agency_id = :agencyId",
				new MapSqlParameterSource("agencyId", agencyId), UUID.class));
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "not_found", "No existe esa agencia", "No encontramos la agencia.");
	}

}
