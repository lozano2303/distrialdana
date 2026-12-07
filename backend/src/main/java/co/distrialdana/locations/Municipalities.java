package co.distrialdana.locations;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lo que los demás módulos pueden saber de los municipios, sin leer las tablas de locations. */
@Service
public class Municipalities {

	private final NamedParameterJdbcTemplate jdbc;

	Municipalities(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** Los que no existen, de menor a mayor; vacío si todos existen. */
	@Transactional(readOnly = true)
	public Set<Integer> unknown(Collection<Integer> municipalityIds) {
		Set<Integer> unknown = new TreeSet<>(municipalityIds);
		if (unknown.isEmpty()) {
			return unknown;
		}
		List<Integer> known = jdbc.queryForList(
				"select municipality_id from locations.municipality where municipality_id in (:ids)",
				new MapSqlParameterSource("ids", unknown), Integer.class);
		known.forEach(unknown::remove);
		return unknown;
	}

	/** La agencia activa que atiende cada municipio; los que no tienen agencia no aparecen. */
	@Transactional(readOnly = true)
	public Map<Integer, Integer> agencies(Collection<Integer> municipalityIds) {
		Map<Integer, Integer> agencies = new HashMap<>();
		if (municipalityIds.isEmpty()) {
			return agencies;
		}
		jdbc.query("""
				select c.municipality_id, c.agency_id from locations.agency_coverage c
				join locations.agency a using (agency_id)
				where a.is_active and c.municipality_id in (:ids)""",
				new MapSqlParameterSource("ids", Set.copyOf(municipalityIds)),
				row -> {
					agencies.put(row.getInt("municipality_id"), row.getInt("agency_id"));
				});
		return agencies;
	}

	/** El nombre con su departamento ("Neiva, Huila") de cada municipio; los que no existen no aparecen. */
	@Transactional(readOnly = true)
	public Map<Integer, String> names(Collection<Integer> municipalityIds) {
		Map<Integer, String> names = new HashMap<>();
		if (municipalityIds.isEmpty()) {
			return names;
		}
		jdbc.query("""
				select m.municipality_id, m.name || ', ' || d.name as name from locations.municipality m
				join locations.department d using (department_id)
				where m.municipality_id in (:ids)""",
				new MapSqlParameterSource("ids", Set.copyOf(municipalityIds)),
				row -> {
					names.put(row.getInt("municipality_id"), row.getString("name"));
				});
		return names;
	}

	/** Los municipios que atiende una agencia; vacío si no existe o no atiende ninguno. */
	@Transactional(readOnly = true)
	public Set<Integer> servedBy(int agencyId) {
		return new TreeSet<>(jdbc.queryForList(
				"select municipality_id from locations.agency_coverage where agency_id = :agencyId",
				new MapSqlParameterSource("agencyId", agencyId), Integer.class));
	}

}
