package co.distrialdana.quotes.infrastructure;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import co.distrialdana.quotes.application.PaymentStore;
import co.distrialdana.quotes.domain.Payment;
import co.distrialdana.quotes.domain.PaymentStatus;

/** Los intentos de pago y los avisos en PostgreSQL (07-quotes.dbml). */
@Repository
class JdbcPaymentStore implements PaymentStore {

	private static final String COLUMNS = """
			select order_payment_id, customer_order_id, gateway_reference, amount, status, last_sequence, paid_at
			from quotes.order_payment""";

	private final NamedParameterJdbcTemplate jdbc;

	JdbcPaymentStore(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Optional<Payment> latest(UUID orderId) {
		return one(COLUMNS + " where customer_order_id = :orderId order by order_payment_id desc limit 1",
				new MapSqlParameterSource("orderId", orderId));
	}

	@Override
	public Optional<Payment> approved(UUID orderId) {
		return one(COLUMNS + " where customer_order_id = :orderId and status = 'approved'",
				new MapSqlParameterSource("orderId", orderId));
	}

	@Override
	public void create(UUID orderId, String gateway, String reference, BigDecimal amount, String method, Instant now) {
		jdbc.update("""
				insert into quotes.order_payment (customer_order_id, gateway, gateway_reference, amount, gateway_method,
				  created_at, updated_at)
				values (:orderId, :gateway, :reference, :amount, :method, :now, :now)""",
				new MapSqlParameterSource("orderId", orderId).addValue("gateway", gateway)
					.addValue("reference", reference)
					.addValue("amount", amount)
					.addValue("method", method)
					.addValue("now", Timestamp.from(now)));
	}

	@Override
	public void cancel(long paymentId, Instant now) {
		jdbc.update("""
				update quotes.order_payment set status = 'cancelled', updated_at = :now
				where order_payment_id = :paymentId and status = 'pending'""",
				new MapSqlParameterSource("paymentId", paymentId).addValue("now", Timestamp.from(now)));
	}

	@Override
	public Optional<Payment> lockByReference(String gateway, String reference) {
		return one(COLUMNS + " where gateway = :gateway and gateway_reference = :reference for update",
				new MapSqlParameterSource("gateway", gateway).addValue("reference", reference));
	}

	@Override
	public boolean seen(String gateway, String eventId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				select exists (select 1 from quotes.payment_webhook_event where gateway = :gateway and event_id = :eventId)""",
				new MapSqlParameterSource("gateway", gateway).addValue("eventId", eventId), Boolean.class));
	}

	@Override
	public boolean record(String gateway, String eventId, String reference, Long paymentId, String eventType,
			int sequence, Outcome outcome, Instant now) {
		return jdbc.update("""
				insert into quotes.payment_webhook_event (gateway, event_id, gateway_reference, order_payment_id,
				  event_type, sequence, outcome, received_at)
				values (:gateway, :eventId, :reference, :paymentId, :eventType, :sequence, :outcome, :now)
				on conflict (gateway, event_id) do nothing""",
				new MapSqlParameterSource("gateway", gateway).addValue("eventId", eventId)
					.addValue("reference", reference)
					.addValue("paymentId", paymentId)
					.addValue("eventType", eventType)
					.addValue("sequence", sequence)
					.addValue("outcome", outcome.name().toLowerCase(Locale.ROOT))
					.addValue("now", Timestamp.from(now))) == 1;
	}

	@Override
	public void apply(long paymentId, PaymentStatus status, int sequence, Instant now) {
		jdbc.update("""
				update quotes.order_payment
				set status = cast(:status as quotes.payment_status_enum), last_sequence = :sequence,
				    paid_at = case when :status = 'approved' then :now else paid_at end,
				    refunded_at = case when :status = 'refunded' then :now else refunded_at end,
				    updated_at = :now
				where order_payment_id = :paymentId""",
				new MapSqlParameterSource("paymentId", paymentId).addValue("status", status.code())
					.addValue("sequence", sequence)
					.addValue("now", Timestamp.from(now)));
	}

	private Optional<Payment> one(String sql, MapSqlParameterSource params) {
		return jdbc.query(sql, params, (rs, n) -> row(rs)).stream().findFirst();
	}

	private static Payment row(ResultSet rs) throws SQLException {
		Timestamp paidAt = rs.getTimestamp("paid_at");
		return new Payment(rs.getLong("order_payment_id"), rs.getObject("customer_order_id", UUID.class),
				rs.getString("gateway_reference"), rs.getBigDecimal("amount"),
				PaymentStatus.valueOf(rs.getString("status").toUpperCase(Locale.ROOT)), rs.getInt("last_sequence"),
				paidAt == null ? null : paidAt.toInstant());
	}

}
