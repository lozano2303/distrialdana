package co.distrialdana.locations;

import java.util.Collection;
import java.util.List;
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

}
