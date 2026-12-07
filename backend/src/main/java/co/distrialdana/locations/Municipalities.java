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

	/** Un municipio por su nombre y el de su departamento, como los escribe el ERP. */
	public record PlaceName(String municipality, String department) {
	}

	/**
	 * El municipio de cada nombre, comparando sin tildes, sin mayúsculas y sin espacios de más; los que no se
	 * encuentran no aparecen. Sirve para traducir la ciudad y el departamento que trae el ERP.
	 */
	@Transactional(readOnly = true)
	public Map<PlaceName, Integer> idsByName(Collection<PlaceName> places) {
		Map<PlaceName, Integer> ids = new HashMap<>();
		if (places.isEmpty()) {
			return ids;
		}
		List<PlaceName> list = List.copyOf(places);
		jdbc.query("""
				select n.municipality, n.department, min(m.municipality_id) as municipality_id
				from unnest(cast(:municipalities as text[]), cast(:departments as text[])) as n(municipality, department)
				join locations.municipality m
				  on locations.search_key(m.name) = locations.search_key(regexp_replace(btrim(n.municipality), '[[:space:]]+', ' ', 'g'))
				join locations.department d
				  on d.department_id = m.department_id
				 and locations.search_key(d.name) = locations.search_key(regexp_replace(btrim(n.department), '[[:space:]]+', ' ', 'g'))
				group by n.municipality, n.department""",
				new MapSqlParameterSource("municipalities", list.stream().map(PlaceName::municipality).toArray(String[]::new))
					.addValue("departments", list.stream().map(PlaceName::department).toArray(String[]::new)),
				row -> {
					ids.put(new PlaceName(row.getString("municipality"), row.getString("department")),
							row.getInt("municipality_id"));
				});
		return ids;
	}

	/** Los municipios que atiende una agencia; vacío si no existe o no atiende ninguno. */
	@Transactional(readOnly = true)
	public Set<Integer> servedBy(int agencyId) {
		return new TreeSet<>(jdbc.queryForList(
				"select municipality_id from locations.agency_coverage where agency_id = :agencyId",
				new MapSqlParameterSource("agencyId", agencyId), Integer.class));
	}

}
