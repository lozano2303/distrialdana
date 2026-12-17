package co.distrialdana.customers;

import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El contador de abuso del cliente (04-customers.dbml, customer_incident): los demás módulos le suman, y con él se
 * suspenden las reservas (HU-CUS-003).
 */
@Service
public class CustomerIncidents {

	private final NamedParameterJdbcTemplate jdbc;

	CustomerIncidents(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Le suma una posible orden falsa. Con el mismo evento suma una sola vez.
	 * @param sourceModule de dónde viene, por ejemplo quotes
	 * @param sourceId lo que la causó, por ejemplo la cotización
	 * @param reason lo que vio quien la marcó; null si no escribió nada
	 */
	@Transactional
	public void addFalseOrder(UUID customerId, String sourceModule, UUID sourceId, UUID eventId, String reason,
			UUID createdBy) {
		jdbc.update("""
				insert into customers.customer_incident (customer_id, incident_type, source_module, source_id,
				  source_event_id, reason, created_by)
				values (:customerId, 'false_order', :sourceModule, :sourceId, :eventId, :reason, :createdBy)
				on conflict (source_event_id) do nothing""", new MapSqlParameterSource("customerId", customerId)
			.addValue("sourceModule", sourceModule)
			.addValue("sourceId", sourceId)
			.addValue("eventId", eventId)
			.addValue("reason", reason)
			.addValue("createdBy", createdBy));
	}

}
