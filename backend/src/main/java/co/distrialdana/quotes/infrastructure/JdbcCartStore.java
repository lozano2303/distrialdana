package co.distrialdana.quotes.infrastructure;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import co.distrialdana.quotes.application.CartStore;
import co.distrialdana.quotes.domain.Cart;

/** El carrito en PostgreSQL (07-quotes.dbml). */
@Repository
class JdbcCartStore implements CartStore {

	private static final String SELECT = "select cart_id, customer_id, version from quotes.cart where app_user_id = :userId";

	private final NamedParameterJdbcTemplate jdbc;

	JdbcCartStore(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Optional<Cart> find(UUID userId) {
		return read(SELECT, userId);
	}

	@Override
	public Cart lockOrCreate(UUID userId) {
		jdbc.getJdbcOperations().queryForObject("select set_config('lock_timeout', '5s', true)", String.class);
		jdbc.update("insert into quotes.cart (app_user_id) values (:userId) on conflict (app_user_id) do nothing",
				new MapSqlParameterSource("userId", userId));
		return read(SELECT + " for update", userId).orElseThrow();
	}

	private Optional<Cart> read(String sql, UUID userId) {
		record Row(UUID cartId, UUID customerId, long version) {
		}
		return jdbc.query(sql, new MapSqlParameterSource("userId", userId),
				(rs, n) -> new Row(rs.getObject("cart_id", UUID.class), rs.getObject("customer_id", UUID.class),
						rs.getLong("version")))
			.stream()
			.findFirst()
			.map(row -> new Cart(row.cartId(), row.customerId(), items(row.cartId()), row.version()));
	}

	private Map<UUID, Integer> items(UUID cartId) {
		Map<UUID, Integer> items = new LinkedHashMap<>();
		jdbc.query("""
				select presentation_id, boxes from quotes.cart_item where cart_id = :cartId
				order by created_at, presentation_id""", new MapSqlParameterSource("cartId", cartId), row -> {
			items.put(row.getObject("presentation_id", UUID.class), row.getInt("boxes"));
		});
		return items;
	}

	@Override
	public void save(Cart cart, Instant now) {
		MapSqlParameterSource params = new MapSqlParameterSource("cartId", cart.cartId())
			.addValue("customerId", cart.customerId())
			.addValue("now", Timestamp.from(now));
		jdbc.update("""
				update quotes.cart set customer_id = :customerId, version = version + 1, last_activity_at = :now,
				  updated_at = :now
				where cart_id = :cartId""", params);
		if (cart.isEmpty()) {
			jdbc.update("delete from quotes.cart_item where cart_id = :cartId", params);
			return;
		}
		jdbc.update("delete from quotes.cart_item where cart_id = :cartId and presentation_id not in (:ids)",
				params.addValue("ids", cart.items().keySet()));
		jdbc.batchUpdate("""
				insert into quotes.cart_item (cart_id, presentation_id, boxes, created_at, updated_at)
				values (:cartId, :presentationId, :boxes, :now, :now)
				on conflict (cart_id, presentation_id) do update
				set boxes = excluded.boxes, updated_at = excluded.updated_at
				where cart_item.boxes <> excluded.boxes""",
				cart.items()
					.entrySet()
					.stream()
					.map(item -> new MapSqlParameterSource("cartId", cart.cartId())
						.addValue("presentationId", item.getKey())
						.addValue("boxes", item.getValue())
						.addValue("now", Timestamp.from(now)))
					.toArray(SqlParameterSource[]::new));
	}

}
