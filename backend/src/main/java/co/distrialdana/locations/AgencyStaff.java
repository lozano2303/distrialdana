package co.distrialdana.locations;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lo que los demás módulos pueden saber del personal de cada agencia (Q-054), sin leer las tablas de locations. Quien no
 * tiene agencia recibe los avisos de todas.
 */
@Service
public class AgencyStaff {

	private final NamedParameterJdbcTemplate jdbc;

	AgencyStaff(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** La agencia de cada una de esas cuentas; las que no tienen agencia no aparecen. */
	@Transactional(readOnly = true)
	public Map<UUID, Integer> agencyOf(Collection<UUID> userIds) {
		Map<UUID, Integer> agencies = new HashMap<>();
		if (userIds.isEmpty()) {
			return agencies;
		}
		jdbc.query("select app_user_id, agency_id from locations.agency_staff where app_user_id in (:ids)",
				new MapSqlParameterSource("ids", Set.copyOf(userIds)), row -> {
					agencies.put(row.getObject("app_user_id", UUID.class), row.getInt("agency_id"));
				});
		return agencies;
	}

}
