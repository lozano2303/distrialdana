package co.distrialdana.customers;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.service.ReservationSuspensions;

/**
 * El contador de abuso del cliente (06-customers.dbml, customer_incident): los demás módulos le suman, y con él se
 * suspenden las reservas (HU-CUS-003).
 */
@Service
public class CustomerIncidents {

	private final NamedParameterJdbcTemplate jdbc;

	private final ReservationSuspensions suspensions;

	private final Clock clock;

	CustomerIncidents(NamedParameterJdbcTemplate jdbc, ReservationSuspensions suspensions, Clock clock) {
		this.jdbc = jdbc;
		this.suspensions = suspensions;
		this.clock = clock;
	}

	/**
	 * Le suma una posible orden falsa y, si su negocio llegó al límite, le suspende las reservas en la misma
	 * transacción. Con el mismo evento suma una sola vez.
	 * @param sourceModule de dónde viene, por ejemplo quotes
	 * @param sourceId lo que la causó, por ejemplo la cotización
	 * @param reason lo que vio quien la marcó; null si no escribió nada
	 */
	@Transactional
	public void addFalseOrder(UUID customerId, String sourceModule, UUID sourceId, UUID eventId, String reason,
			UUID createdBy) {
		suspensions.lock(customerId);
		int added = jdbc.update("""
				insert into customers.customer_incident (customer_id, incident_type, source_module, source_id,
				  source_event_id, reason, created_by, created_at)
				values (:customerId, 'false_order', :sourceModule, :sourceId, :eventId, :reason, :createdBy, :now)
				on conflict (source_event_id) do nothing""", new MapSqlParameterSource("customerId", customerId)
			.addValue("sourceModule", sourceModule)
			.addValue("sourceId", sourceId)
			.addValue("eventId", eventId)
			.addValue("reason", reason)
			.addValue("createdBy", createdBy)
			.addValue("now", Timestamp.from(clock.instant())));
		if (added == 1) {
			suspensions.suspendIfNeeded(customerId);
		}
	}

}
