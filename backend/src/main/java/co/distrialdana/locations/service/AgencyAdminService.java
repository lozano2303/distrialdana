package co.distrialdana.locations.service;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.locations.AgencyCoverageChanged;
import co.distrialdana.locations.persistence.Agency;
import co.distrialdana.locations.persistence.AgencyRepository;
import co.distrialdana.locations.service.TerritoryViews.AgencyView;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.AuditTrail;
import tools.jackson.databind.json.JsonMapper;

/**
 * El administrador crea y cambia las agencias y su cobertura (HU-LOC-001 CA4).
 * <ul>
 * <li>Solo hay una sede principal: para marcar otra, primero se desmarca la actual.</li>
 * <li>Una agencia inactiva no atiende municipios ni puede ser la sede principal.</li>
 * <li>Cada municipio lo atiende una sola agencia: si otra lo tenía, pasa a esta.</li>
 * <li>Cada municipio que cambia de agencia publica {@link AgencyCoverageChanged}; cada cambio queda en audit_log.</li>
 * </ul>
 */
@Service
public class AgencyAdminService {

	private static final String MODULE = "locations";

	private final AgencyRepository agencies;

	private final TerritoryService territory;

	private final NamedParameterJdbcTemplate jdbc;

	private final AuditTrail audit;

	private final ApplicationEventPublisher events;

	private final JsonMapper json;

	AgencyAdminService(AgencyRepository agencies, TerritoryService territory, NamedParameterJdbcTemplate jdbc,
			AuditTrail audit, ApplicationEventPublisher events, JsonMapper json) {
		this.agencies = agencies;
		this.territory = territory;
		this.jdbc = jdbc;
		this.audit = audit;
		this.events = events;
		this.json = json;
	}

	/** Lo que se puede cambiar de una agencia. En un PATCH, null deja el valor como está. */
	public record AgencyChanges(String name, Integer municipalityId, Boolean isHeadquarters, Boolean isActive) {
	}

	@Transactional
	public AgencyView create(UUID adminId, AgencyChanges input, InetAddress ip) {
		String name = input.name().strip();
		short municipalityId = requireMunicipality(input.municipalityId());
		boolean headquarters = Boolean.TRUE.equals(input.isHeadquarters());
		if (agencies.existsByNameIgnoreCase(name)) {
			throw nameTaken(name);
		}
		if (headquarters) {
			requireNoOtherHeadquarters(null);
		}
		Agency agency = agencies.saveAndFlush(new Agency(name, municipalityId, headquarters, adminId));
		audit.record(adminId, MODULE, "agency.create", "agency", agency.getId().toString(), null,
				json.writeValueAsString(snapshot(agency)), ip);
		return view(agency.getId());
	}

	/** Devuelve la agencia como quedó y su ETag. Si {@code ifMatch} llega y no es el actual, responde 412. */
	@Transactional
	public Tagged update(UUID adminId, int agencyId, AgencyChanges changes, String ifMatch, InetAddress ip) {
		Agency agency = lock(agencyId);
		requireMatch(agency, ifMatch);
		Map<String, Object> before = snapshot(agency);

		String name = changes.name() == null ? agency.getName() : changes.name().strip();
		short municipalityId = changes.municipalityId() == null ? agency.getMunicipalityId()
				: requireMunicipality(changes.municipalityId());
		boolean headquarters = changes.isHeadquarters() == null ? agency.isHeadquarters() : changes.isHeadquarters();
		boolean active = changes.isActive() == null ? agency.isActive() : changes.isActive();

		if (!name.equalsIgnoreCase(agency.getName()) && agencies.existsByNameIgnoreCaseAndIdNot(name, agency.getId())) {
			throw nameTaken(name);
		}
		if (headquarters && !active) {
			throw new ApiException(HttpStatus.CONFLICT, "headquarters_inactive", "La sede principal no se desactiva",
					"Marca otra agencia como sede principal antes de desactivar esta.");
		}
		if (headquarters && !agency.isHeadquarters()) {
			requireNoOtherHeadquarters(agency.getId());
		}
		if (!active && agency.isActive() && !coverage(agency.getId()).isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "agency_has_coverage", "La agencia todavía atiende municipios",
					"Pasa sus municipios a otra agencia antes de desactivarla.");
		}
		if (!active && agency.isActive() && Boolean.TRUE.equals(jdbc.queryForObject(
				"select exists (select 1 from locations.agency_staff where agency_id = :agencyId)",
				new MapSqlParameterSource("agencyId", agency.getId()), Boolean.class))) {
			throw new ApiException(HttpStatus.CONFLICT, "agency_has_staff", "La agencia todavía tiene personal",
					"Pasa su personal a otra agencia o déjalo sin agencia antes de desactivarla.");
		}

		agency.update(name, municipalityId, headquarters, active, adminId);
		agencies.flush();
		Map<String, Object> after = snapshot(agency);
		if (!after.equals(before)) {
			audit.record(adminId, MODULE, "agency.update", "agency", agency.getId().toString(),
					json.writeValueAsString(before), json.writeValueAsString(after), ip);
		}
		AgencyView view = view(agency.getId());
		return new Tagged(view, tag(view));
	}

	/**
	 * Reemplaza los municipios que atiende la agencia. Los que tenía otra agencia pasan a esta; los que deja de atender
	 * quedan fuera de cobertura. Devuelve el ETag nuevo.
	 */
	@Transactional
	public String replaceCoverage(UUID adminId, int agencyId, Collection<Integer> municipalityIds, String ifMatch,
			InetAddress ip) {
		Agency agency = lock(agencyId);
		requireMatch(agency, ifMatch);
		if (!agency.isActive()) {
			throw new ApiException(HttpStatus.CONFLICT, "agency_inactive", "La agencia está inactiva",
					"Actívala antes de asignarle municipios.");
		}
		Set<Integer> wanted = new TreeSet<>(municipalityIds);
		requireMunicipalities(wanted);

		Set<Integer> before = coverage(agency.getId());
		if (before.equals(wanted)) {
			return tag(view(agency.getId()));
		}
		MapSqlParameterSource params = new MapSqlParameterSource().addValue("agencyId", agency.getId())
			.addValue("wanted", wanted.isEmpty() ? List.of(-1) : wanted)
			.addValue("adminId", adminId);

		// Primero se sueltan los que pasan a esta agencia, con la agencia que los tenía: cada uno cambia de agencia
		Map<Integer, Integer> taken = new TreeMap<>();
		jdbc.query("""
				delete from locations.agency_coverage
				where municipality_id in (:wanted) and agency_id <> :agencyId
				returning municipality_id, agency_id
				""", params, (java.sql.ResultSet rs) -> {
			taken.put(rs.getInt("municipality_id"), rs.getInt("agency_id"));
		});
		jdbc.update("""
				delete from locations.agency_coverage
				where agency_id = :agencyId and municipality_id not in (:wanted)
				""", params);
		for (Integer municipalityId : wanted) {
			if (!before.contains(municipalityId)) {
				jdbc.update("""
						insert into locations.agency_coverage (agency_id, municipality_id, updated_by)
						values (:agencyId, :municipalityId, :adminId)
						""", new MapSqlParameterSource(params.getValues()).addValue("municipalityId", municipalityId));
			}
		}

		int id = agency.getId();
		for (Integer municipalityId : wanted) {
			if (!before.contains(municipalityId)) {
				events.publishEvent(new AgencyCoverageChanged(municipalityId, taken.get(municipalityId), id, adminId));
			}
		}
		for (Integer municipalityId : before) {
			if (!wanted.contains(municipalityId)) {
				events.publishEvent(new AgencyCoverageChanged(municipalityId, id, null, adminId));
			}
		}
		Map<String, Object> moved = new LinkedHashMap<>();
		taken.forEach((municipality, from) -> moved.put(municipality.toString(), from));
		audit.record(adminId, MODULE, "agency_coverage.update", "agency", Integer.toString(id),
				json.writeValueAsString(Map.of("municipalityIds", before)),
				json.writeValueAsString(Map.of("municipalityIds", wanted, "takenFrom", moved)), ip);
		return tag(view(id));
	}

	/** La agencia con su ETag, para GET /agencies/{agencyId}. */
	@Transactional(readOnly = true)
	public Tagged get(int agencyId) {
		AgencyView view = territory.agency(agencyId).orElseThrow(AgencyAdminService::notFound);
		return new Tagged(view, tag(view));
	}

	public record Tagged(AgencyView agency, String tag) {
	}

	/** El ETag de una agencia: cambia si cambia cualquiera de sus datos o su cobertura. */
	static String tag(AgencyView agency) {
		String coverage = agency.coverage()
			.stream()
			.map(municipality -> Integer.toString(municipality.municipalityId()))
			.collect(Collectors.joining(","));
		String value = agency.name() + "|" + agency.municipalityId() + "|" + agency.isHeadquarters() + "|"
				+ agency.isActive() + "|" + coverage;
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
			return "\"" + HexFormat.of().formatHex(hash, 0, 16) + "\"";
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("La JVM no tiene SHA-256", ex);
		}
	}

	private Agency lock(int agencyId) {
		if (agencyId < 1 || agencyId > Short.MAX_VALUE) {
			throw notFound();
		}
		return agencies.lockById((short) agencyId).orElseThrow(AgencyAdminService::notFound);
	}

	private void requireMatch(Agency agency, String ifMatch) {
		if (ifMatch != null && !"*".equals(ifMatch) && !tag(view(agency.getId())).equals(ifMatch)) {
			throw new ApiException(HttpStatus.PRECONDITION_FAILED, "precondition_failed", "Alguien cambió esta agencia",
					"La agencia o su cobertura cambiaron mientras la editabas. Vuelve a cargarla.");
		}
	}

	private AgencyView view(int agencyId) {
		return territory.agency(agencyId).orElseThrow(AgencyAdminService::notFound);
	}

	private Set<Integer> coverage(int agencyId) {
		return new TreeSet<>(jdbc.queryForList(
				"select municipality_id from locations.agency_coverage where agency_id = :agencyId",
				new MapSqlParameterSource("agencyId", agencyId), Integer.class));
	}

	private void requireNoOtherHeadquarters(Short agencyId) {
		agencies.findByHeadquartersTrue().filter(current -> !current.getId().equals(agencyId)).ifPresent(current -> {
			throw new ApiException(HttpStatus.CONFLICT, "headquarters_exists", "Ya hay una sede principal",
					"Desmarca la sede principal actual, " + current.getName() + ", antes de marcar otra.");
		});
	}

	private short requireMunicipality(Integer municipalityId) {
		requireMunicipalities(Set.of(municipalityId));
		return municipalityId.shortValue();
	}

	private void requireMunicipalities(Set<Integer> ids) {
		if (ids.isEmpty()) {
			return;
		}
		Set<Integer> known = new TreeSet<>(jdbc.queryForList(
				"select municipality_id from locations.municipality where municipality_id in (:ids)",
				new MapSqlParameterSource("ids", ids), Integer.class));
		Set<Integer> unknown = new TreeSet<>(ids);
		unknown.removeAll(known);
		if (!unknown.isEmpty()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "unknown_municipality", "Ese municipio no existe",
					"No existe el municipio "
							+ unknown.stream().map(String::valueOf).collect(Collectors.joining(", ")) + ".");
		}
	}

	private static Map<String, Object> snapshot(Agency agency) {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("name", agency.getName());
		values.put("municipalityId", agency.getMunicipalityId());
		values.put("isHeadquarters", agency.isHeadquarters());
		values.put("isActive", agency.isActive());
		return values;
	}

	private static ApiException nameTaken(String name) {
		return new ApiException(HttpStatus.CONFLICT, "agency_name_taken", "Ya hay una agencia con ese nombre",
				"Ya existe la agencia " + name + ". Usa otro nombre.");
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "not_found", "No existe esa agencia",
				"No encontramos la agencia.");
	}

}
