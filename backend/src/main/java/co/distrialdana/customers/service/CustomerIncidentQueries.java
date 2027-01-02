package co.distrialdana.customers.service;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.platform.ApiException;
import co.distrialdana.security.Accounts;

/** Las incidencias de todo el negocio de un cliente, para el personal (HU-CUS-003). El cliente no las ve. */
@Service
public class CustomerIncidentQueries {

	private final NamedParameterJdbcTemplate jdbc;

	private final Accounts accounts;

	CustomerIncidentQueries(NamedParameterJdbcTemplate jdbc, Accounts accounts) {
		this.jdbc = jdbc;
		this.accounts = accounts;
	}

	/** Un caso (contracts/06-customers.yaml, Incident). */
	public record IncidentView(long incidentId, String incidentType, UUID customerId, String address, UUID sourceId,
			String reason, String createdByName, Instant createdAt) {
	}

	/** Una página de casos; {@code nextCursor} es null cuando no hay más. */
	public record IncidentPage(List<IncidentView> items, String nextCursor) {

		public IncidentPage {
			items = List.copyOf(items);
		}

	}

	/** Las más nuevas primero, desde cualquiera de sus sucursales. */
	@Transactional(readOnly = true)
	public IncidentPage page(UUID customerId, int limit, String after) {
		Cursor cursor = after == null ? null : Cursor.decode(after);
		CustomerQueryService.requireCustomer(jdbc, customerId);
		record Row(IncidentView view, UUID createdBy) {
		}
		List<Row> rows = jdbc.query("""
				select i.customer_incident_id, i.incident_type::text as incident_type, i.customer_id, i.source_id, i.reason,
				       i.created_by, i.created_at,
				       coalesce((select b.address from customers.business_registration_branch b
				                 join customers.business_registration r using (business_registration_id)
				                 where b.customer_id = i.customer_id and r.status = 'approved' limit 1), c.address) as address
				from customers.customer_incident i
				join customers.customer c on c.customer_id = i.customer_id
				where i.customer_id in """ + BusinessCustomers.of(":customerId") + """
				  and (cast(:afterAt as timestamptz) is null
				       or (i.created_at, i.customer_incident_id) < (cast(:afterAt as timestamptz), cast(:afterId as bigint)))
				order by i.created_at desc, i.customer_incident_id desc
				limit :limit""", new MapSqlParameterSource("customerId", customerId).addValue("limit", limit + 1)
			.addValue("afterAt", cursor == null ? null : Timestamp.from(cursor.createdAt()))
			.addValue("afterId", cursor == null ? null : cursor.id()),
				(rs, n) -> new Row(new IncidentView(rs.getLong("customer_incident_id"), rs.getString("incident_type"),
						rs.getObject("customer_id", UUID.class), rs.getString("address"),
						rs.getObject("source_id", UUID.class), rs.getString("reason"), null,
						rs.getTimestamp("created_at").toInstant()), rs.getObject("created_by", UUID.class)));
		String next = null;
		if (rows.size() > limit) {
			rows = rows.subList(0, limit);
			IncidentView last = rows.getLast().view();
			next = new Cursor(last.createdAt(), last.incidentId()).encode();
		}
		Map<UUID, String> names = accounts
			.names(rows.stream().map(Row::createdBy).filter(Objects::nonNull).collect(Collectors.toSet()));
		return new IncidentPage(rows.stream().map(row -> {
			IncidentView i = row.view();
			return new IncidentView(i.incidentId(), i.incidentType(), i.customerId(), i.address(), i.sourceId(),
					i.reason(), row.createdBy() == null ? null : names.get(row.createdBy()), i.createdAt());
		}).toList(), next);
	}

	private record Cursor(Instant createdAt, long id) {

		String encode() {
			String raw = createdAt.getEpochSecond() + "_" + createdAt.getNano() + "_" + id;
			return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
		}

		static Cursor decode(String value) {
			try {
				String[] parts = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8).split("_");
				return new Cursor(Instant.ofEpochSecond(Long.parseLong(parts[0]), Integer.parseInt(parts[1])),
						Long.parseLong(parts[2]));
			}
			catch (IllegalArgumentException | ArrayIndexOutOfBoundsException | java.time.DateTimeException ex) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_cursor", "El cursor no es válido",
						"Usa el nextCursor que devolvió la página anterior.");
			}
		}

	}

}
