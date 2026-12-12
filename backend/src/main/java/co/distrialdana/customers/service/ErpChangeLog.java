package co.distrialdana.customers.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import co.distrialdana.customers.persistence.ErpChange;
import co.distrialdana.customers.persistence.ErpChangeRepository;
import co.distrialdana.customers.persistence.ErpChangeType;
import tools.jackson.databind.json.JsonMapper;

/** La lista de cambios que cartera carga en el ERP. No se edita: cada cambio agrega una línea y vale la más nueva. */
@Component
class ErpChangeLog {

	private final ErpChangeRepository changes;

	private final NamedParameterJdbcTemplate jdbc;

	private final JsonMapper json;

	ErpChangeLog(ErpChangeRepository changes, NamedParameterJdbcTemplate jdbc, JsonMapper json) {
		this.changes = changes;
		this.jdbc = jdbc;
		this.json = json;
	}

	/** Un dato que cambió frente al ERP; {@code erpValue} es null si allá no está o no se sabe cómo está. */
	record Change(String field, String erpValue, String newValue) {
	}

	/** Agrega la línea; sin cambios no agrega nada. */
	void add(UUID customerId, ErpChangeType type, List<Change> line, UUID registrationId) {
		if (!line.isEmpty()) {
			changes.save(new ErpChange(customerId, type, json.writeValueAsString(line), registrationId));
		}
	}

	/**
	 * Cómo va a quedar en el ERP un dato que aquí solo cambia con la importación: el de la última línea de la lista, si
	 * falta cargarla o si no ha llegado una importación después de ella. Vacío si manda lo que trajo la importación.
	 */
	Optional<String> pendingValue(UUID customerId, String field) {
		return jdbc.queryForList("""
				select change ->> 'newValue'
				from customers.erp_change e
				join customers.customer c using (customer_id)
				cross join lateral jsonb_array_elements(e.changes) change
				where e.customer_id = :customerId and change ->> 'field' = :field and change ->> 'newValue' is not null
				  and (e.exported_at is null or c.synced_at is null or e.exported_at > c.synced_at)
				order by e.erp_change_id desc limit 1""",
				new MapSqlParameterSource("customerId", customerId).addValue("field", field), String.class)
			.stream()
			.findFirst();
	}

}
