package co.distrialdana.quotes.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import co.distrialdana.quotes.application.OrderStore;
import co.distrialdana.quotes.domain.Delivery;
import co.distrialdana.quotes.domain.Order;
import co.distrialdana.quotes.domain.PaymentMethod;
import co.distrialdana.quotes.domain.Quote;

/** Los pedidos en PostgreSQL (07-quotes.dbml). */
@Repository
class JdbcOrderStore implements OrderStore {

	private static final String SELECT = """
			select o.customer_order_id, o.order_number, o.quote_id, s.code as status, o.customer_id, o.confirmed_by,
			       m.code as payment_method, o.delivery_type, o.delivery_address, o.delivery_municipality_id,
			       o.delivery_note, o.delivery_confirmed_by, o.delivery_confirmed_at, o.subtotal_amount, o.tax_amount,
			       o.total_amount, o.created_at, o.version
			from quotes.customer_order o
			join quotes.order_status s on s.order_status_id = o.order_status_id
			join quotes.payment_method m on m.payment_method_id = o.payment_method_id
			where o.customer_order_id = :orderId""";

	private final NamedParameterJdbcTemplate jdbc;

	JdbcOrderStore(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Order create(Quote quote, UUID confirmedBy, PaymentMethod method, Delivery delivery, int year, Instant now) {
		Quote.Amounts amounts = quote.amounts();
		MapSqlParameterSource params = new MapSqlParameterSource("quoteId", quote.quoteId())
			.addValue("sequence", "quotes.order_number_" + year + "_seq")
			.addValue("prefix", "PED-" + year + "-")
			.addValue("customerId", quote.customerId())
			.addValue("confirmedBy", confirmedBy)
			.addValue("method", method.code())
			.addValue("deliveryType", delivery.otherAddress() ? "other_address" : "registered_address")
			.addValue("address", delivery.address())
			.addValue("municipalityId", delivery.municipalityId())
			.addValue("note", delivery.note())
			.addValue("subtotal", amounts.subtotal())
			.addValue("tax", amounts.tax())
			.addValue("total", amounts.total())
			.addValue("now", Timestamp.from(now));
		UUID orderId = jdbc.queryForObject("""
				insert into quotes.customer_order (order_number, quote_id, order_status_id, customer_id, confirmed_by,
				  payment_method_id, delivery_type, delivery_address, delivery_municipality_id, delivery_note,
				  subtotal_amount, tax_amount, total_amount, created_at, updated_at)
				values (:prefix || lpad(cast(nextval(cast(:sequence as regclass)) as varchar), 6, '0'), :quoteId,
				  (select order_status_id from quotes.order_status where code = 'confirmed'), :customerId, :confirmedBy,
				  (select payment_method_id from quotes.payment_method where code = :method),
				  cast(:deliveryType as quotes.delivery_type_enum), :address, :municipalityId, :note, :subtotal, :tax,
				  :total, :now, :now)
				returning customer_order_id""", params, UUID.class);
		jdbc.update("""
				insert into quotes.order_status_history (customer_order_id, order_status_id, changed_by, created_at)
				select customer_order_id, order_status_id, :confirmedBy, :now from quotes.customer_order
				where customer_order_id = :orderId""", params.addValue("orderId", orderId));
		return find(orderId).orElseThrow();
	}

	@Override
	public Optional<Order> find(UUID orderId) {
		MapSqlParameterSource params = new MapSqlParameterSource("orderId", orderId);
		List<Order.Change> history = jdbc.query("""
				select s.code, h.note, h.created_at from quotes.order_status_history h
				join quotes.order_status s on s.order_status_id = h.order_status_id
				where h.customer_order_id = :orderId order by h.created_at, h.order_status_history_id""", params,
				(rs, n) -> new Order.Change(rs.getString("code"), rs.getString("note"), instant(rs, "created_at")));
		return jdbc.query(SELECT, params, (rs, n) -> row(rs, history)).stream().findFirst();
	}

	@Override
	public Optional<Order> lock(UUID orderId) {
		jdbc.getJdbcOperations().queryForObject("select set_config('lock_timeout', '5s', true)", String.class);
		jdbc.queryForList("select customer_order_id from quotes.customer_order where customer_order_id = :orderId for update",
				new MapSqlParameterSource("orderId", orderId), UUID.class);
		return find(orderId);
	}

	@Override
	public Map<UUID, OrderRef> ofQuotes(Collection<UUID> quoteIds) {
		if (quoteIds.isEmpty()) {
			return Map.of();
		}
		record Row(UUID quoteId, OrderRef order) {
		}
		return jdbc.query("""
				select quote_id, customer_order_id, order_number from quotes.customer_order where quote_id in (:ids)""",
				new MapSqlParameterSource("ids", quoteIds),
				(rs, n) -> new Row(rs.getObject("quote_id", UUID.class),
						new OrderRef(rs.getObject("customer_order_id", UUID.class), rs.getString("order_number"))))
			.stream()
			.collect(Collectors.toMap(Row::quoteId, Row::order));
	}

	@Override
	public void confirmDelivery(UUID orderId, UUID advisorId, Instant now) {
		jdbc.update("""
				update quotes.customer_order
				set delivery_confirmed_by = :advisorId, delivery_confirmed_at = :now, version = version + 1,
				    updated_at = :now
				where customer_order_id = :orderId""",
				new MapSqlParameterSource("orderId", orderId).addValue("advisorId", advisorId)
					.addValue("now", Timestamp.from(now)));
	}

	@Override
	public List<Method> activeMethods() {
		record Row(String code, String name, boolean online) {
		}
		// Una forma de pago que la plataforma todavía no maneja no se ofrece
		return jdbc.query("""
				select code, name, is_online from quotes.payment_method where is_active order by payment_method_id""",
				(rs, n) -> new Row(rs.getString("code"), rs.getString("name"), rs.getBoolean("is_online")))
			.stream()
			.flatMap(row -> PaymentMethod.of(row.code()).map(method -> new Method(method, row.name(), row.online()))
				.stream())
			.toList();
	}

	private static Order row(ResultSet rs, List<Order.Change> history) throws SQLException {
		boolean other = "other_address".equals(rs.getString("delivery_type"));
		Integer municipality = rs.getObject("delivery_municipality_id", Integer.class);
		Delivery delivery = new Delivery(other, rs.getString("delivery_address"), municipality,
				rs.getString("delivery_note"), rs.getObject("delivery_confirmed_by", UUID.class),
				instant(rs, "delivery_confirmed_at"));
		return new Order(rs.getObject("customer_order_id", UUID.class), rs.getString("order_number"),
				rs.getObject("quote_id", UUID.class), rs.getString("status"), rs.getObject("customer_id", UUID.class),
				rs.getObject("confirmed_by", UUID.class), PaymentMethod.of(rs.getString("payment_method")).orElseThrow(),
				delivery, rs.getBigDecimal("subtotal_amount"), rs.getBigDecimal("tax_amount"),
				rs.getBigDecimal("total_amount"), instant(rs, "created_at"), rs.getLong("version"), history);
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp value = rs.getTimestamp(column);
		return value == null ? null : value.toInstant();
	}

}
