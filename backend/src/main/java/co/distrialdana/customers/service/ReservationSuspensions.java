package co.distrialdana.customers.service;

import java.net.InetAddress;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.customers.CustomerReservationsRestored;
import co.distrialdana.customers.CustomerReservationsSuspended;
import co.distrialdana.platform.ApiException;
import co.distrialdana.security.Accounts;
import co.distrialdana.security.AuditTrail;
import tools.jackson.databind.json.JsonMapper;

/**
 * Suspender las reservas de un negocio por posibles órdenes falsas, y levantarlas (HU-CUS-003,
 * 12-ux-ui/reservation-suspension.md).
 * <ul>
 * <li>Solo la plataforma suspende; solo un administrador levanta.</li>
 * <li>La suspensión es una fila, en la sucursal que llegó al límite, y cubre todo el negocio.</li>
 * <li>Levantarla empieza la cuenta de cero.</li>
 * </ul>
 */
@Service
@EnableConfigurationProperties(FalseOrderProperties.class)
public class ReservationSuspensions {

	private static final String ENTITY = "customer_reservation_suspension";

	private final NamedParameterJdbcTemplate jdbc;

	private final FalseOrderProperties falseOrders;

	private final Accounts accounts;

	private final AuditTrail audit;

	private final ApplicationEventPublisher events;

	private final JsonMapper json;

	private final Clock clock;

	ReservationSuspensions(NamedParameterJdbcTemplate jdbc, FalseOrderProperties falseOrders, Accounts accounts,
			AuditTrail audit, ApplicationEventPublisher events, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.falseOrders = falseOrders;
		this.accounts = accounts;
		this.audit = audit;
		this.events = events;
		this.json = json;
		this.clock = clock;
	}

	/** Una suspensión, activa o ya levantada (contracts/06-customers.yaml, Suspension). */
	public record SuspensionView(long suspensionId, String reason, boolean suspendedBySystem, Instant liftedAt,
			String liftedByName, String liftNote, Instant createdAt) {
	}

	/**
	 * Bloquea el negocio, antes de sumarle una incidencia o levantarle la suspensión: dos a la vez en sucursales
	 * distintas no crean dos suspensiones. Sin registro aprobado, bloquea solo ese cliente.
	 * @return false si el cliente no existe
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean lock(UUID customerId) {
		MapSqlParameterSource params = new MapSqlParameterSource("customerId", customerId);
		// En orden, por si quedó en dos registros: así ninguno espera al otro para siempre
		if (!jdbc.query("""
				select 1 from customers.business_registration where status = 'approved' and business_registration_id in (
				  select business_registration_id from customers.business_registration_branch
				  where customer_id = :customerId)
				order by business_registration_id for update""", params, (rs, n) -> 1).isEmpty()) {
			return true;
		}
		return !jdbc.query("select 1 from customers.customer where customer_id = :customerId for no key update", params,
				(rs, n) -> 1).isEmpty();
	}

	/** Suspende el negocio si con la incidencia que se acaba de sumar llegó al límite. Va después de {@link #lock}. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void suspendIfNeeded(UUID customerId) {
		Instant now = clock.instant();
		MapSqlParameterSource params = new MapSqlParameterSource("customerId", customerId)
			.addValue("now", Timestamp.from(now))
			.addValue("since", Timestamp.from(now.minus(falseOrders.window())));
		if (Boolean.TRUE.equals(jdbc.queryForObject("select " + BusinessCustomers.suspended(":customerId"), params,
				Boolean.class))) {
			return;
		}
		// Las de antes de la última vez que la levantaron ya las revisó un administrador
		int count = Objects.requireNonNull(jdbc.queryForObject("""
				select count(*) from customers.customer_incident i
				where i.incident_type = 'false_order' and i.created_at >= :since
				  and i.customer_id in """ + BusinessCustomers.of(":customerId") + """
				  and i.created_at > coalesce((select max(s.lifted_at) from customers.customer_reservation_suspension s
				    where s.customer_id in """ + BusinessCustomers.of(":customerId") + "), '-infinity')", params,
				Integer.class));
		if (count < falseOrders.limit()) {
			return;
		}
		long days = falseOrders.window().toDays();
		String reason = count + " cancelaciones por posible orden falsa en " + days + " días";
		Long id = jdbc.queryForObject("""
				insert into customers.customer_reservation_suspension (customer_id, reason, created_at, updated_at)
				values (:customerId, :reason, :now, :now) returning customer_reservation_suspension_id""",
				params.addValue("reason", reason), Long.class);
		audit.record(null, "customers", "customer_reservations.suspend", ENTITY, String.valueOf(id), null,
				json.writeValueAsString(Map.of("reason", reason, "customerId", customerId.toString())), null);
		events.publishEvent(CustomerReservationsSuspended.of(customerId, businessName(customerId), agencies(customerId),
				count, days));
	}

	/** Las del negocio de ese cliente, la activa primero. */
	@Transactional(readOnly = true)
	public List<SuspensionView> history(UUID customerId) {
		CustomerQueryService.requireCustomer(jdbc, customerId);
		record Row(SuspensionView view, UUID liftedBy) {
		}
		List<Row> rows = jdbc.query("""
				select s.customer_reservation_suspension_id, s.reason, s.suspended_by, s.lifted_at, s.lifted_by,
				       s.lift_note, s.created_at
				from customers.customer_reservation_suspension s
				where s.customer_id in """ + BusinessCustomers.of(":customerId") + """
				 order by (s.lifted_at is null) desc, s.created_at desc, s.customer_reservation_suspension_id desc""",
				new MapSqlParameterSource("customerId", customerId), (rs, n) -> {
					Timestamp liftedAt = rs.getTimestamp("lifted_at");
					return new Row(new SuspensionView(rs.getLong("customer_reservation_suspension_id"),
							rs.getString("reason"), rs.getObject("suspended_by") == null,
							liftedAt == null ? null : liftedAt.toInstant(), null, rs.getString("lift_note"),
							rs.getTimestamp("created_at").toInstant()), rs.getObject("lifted_by", UUID.class));
				});
		Map<UUID, String> names = accounts
			.names(rows.stream().map(Row::liftedBy).filter(Objects::nonNull).collect(Collectors.toSet()));
		return rows.stream().map(row -> {
			SuspensionView s = row.view();
			return new SuspensionView(s.suspensionId(), s.reason(), s.suspendedBySystem(), s.liftedAt(),
					row.liftedBy() == null ? null : names.get(row.liftedBy()), s.liftNote(), s.createdAt());
		}).toList();
	}

	/** El administrador la levanta desde cualquier sucursal. Las incidencias quedan, pero ya no cuentan. */
	@Transactional
	public void lift(UUID adminId, UUID customerId, String note, InetAddress ip) {
		if (!lock(customerId)) {
			throw CustomerQueryService.notFound();
		}
		String reviewed = note.strip();
		// Pueden ser varias si se suspendieron por separado y después se unieron al mismo negocio
		List<Long> lifted = jdbc.queryForList("""
				update customers.customer_reservation_suspension
				set lifted_at = :now, lifted_by = :adminId, lift_note = :note, updated_at = :now
				where lifted_at is null and customer_id in """ + BusinessCustomers.of(":customerId")
				+ " returning customer_reservation_suspension_id",
				new MapSqlParameterSource("customerId", customerId).addValue("now", Timestamp.from(clock.instant()))
					.addValue("adminId", adminId)
					.addValue("note", reviewed),
				Long.class);
		if (lifted.isEmpty()) {
			throw new ApiException(HttpStatus.CONFLICT, "reservations_not_suspended",
					"Las reservas no están suspendidas", "Esa suspensión ya se había levantado.");
		}
		for (Long id : lifted) {
			audit.record(adminId, "customers", "customer_reservations.lift", ENTITY, String.valueOf(id), null,
					json.writeValueAsString(Map.of("note", reviewed, "customerId", customerId.toString())), ip);
		}
		events.publishEvent(CustomerReservationsRestored.of(customerId, owner(customerId), adminId));
	}

	private UUID owner(UUID customerId) {
		return jdbc.queryForList("""
				select r.app_user_id from customers.business_registration r
				join customers.business_registration_branch b using (business_registration_id)
				where b.customer_id = :customerId and r.status = 'approved'""",
				new MapSqlParameterSource("customerId", customerId), UUID.class).stream().findFirst().orElse(null);
	}

	/** Como lo llama el cliente en su registro; sin registro aprobado, como está en el ERP. */
	private String businessName(UUID customerId) {
		return jdbc.queryForObject("""
				select coalesce((select r.business_name from customers.business_registration r
				                 join customers.business_registration_branch b using (business_registration_id)
				                 where b.customer_id = c.customer_id and r.status = 'approved' limit 1), c.business_name)
				from customers.customer c where c.customer_id = :customerId""",
				new MapSqlParameterSource("customerId", customerId), String.class);
	}

	private Set<Integer> agencies(UUID customerId) {
		return new HashSet<>(jdbc.queryForList("select distinct c.agency_id from customers.customer c where c.customer_id in "
				+ BusinessCustomers.of(":customerId"), new MapSqlParameterSource("customerId", customerId), Integer.class));
	}

}
