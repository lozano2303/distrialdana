package co.distrialdana.locations;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lo que los demás módulos pueden saber de las agencias, sin leer las tablas de locations. */
@Service
public class Agencies {

	private final NamedParameterJdbcTemplate jdbc;

	Agencies(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * La agencia de cada nombre, comparando sin tildes, sin mayúsculas y sin espacios de más; los que no existen no
	 * aparecen. Sirve para traducir los nombres que trae el ERP.
	 */
	@Transactional(readOnly = true)
	public Map<String, Integer> idsByName(Collection<String> names) {
		Map<String, Integer> ids = new HashMap<>();
		if (names.isEmpty()) {
			return ids;
		}
		jdbc.query("""
				select n.name, a.agency_id from unnest(cast(:names as text[])) as n(name)
				join locations.agency a
				  on locations.search_key(regexp_replace(btrim(a.name), '[[:space:]]+', ' ', 'g'))
				   = locations.search_key(regexp_replace(btrim(n.name), '[[:space:]]+', ' ', 'g'))""",
				new MapSqlParameterSource("names", names.toArray(String[]::new)),
				row -> {
					ids.putIfAbsent(row.getString("name"), row.getInt("agency_id"));
				});
		return ids;
	}

}
