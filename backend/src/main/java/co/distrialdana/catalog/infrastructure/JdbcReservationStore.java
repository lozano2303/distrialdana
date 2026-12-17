package co.distrialdana.catalog.infrastructure;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import co.distrialdana.catalog.application.ReservationStore;
import co.distrialdana.catalog.domain.CartHold;
import co.distrialdana.catalog.domain.StockItem;
import co.distrialdana.catalog.service.CatalogService;

/** El stock y las reservas en PostgreSQL (05-catalog.dbml). */
@Repository
class JdbcReservationStore implements ReservationStore {

	/** Cuánto se espera por un bloqueo. Tiene que ser menor que {@link CartHold#RENEWAL_MARGIN}. */
	private static final String LOCK_TIMEOUT = "5s";

	private static final int EXPIRED_PER_PASS = 1000;

	private static final RowMapper<StockItem> STOCK_ITEM = (rs, n) -> new StockItem(rs.getInt("agency_id"),
			rs.getObject("presentation_id", UUID.class));

	private final NamedParameterJdbcTemplate jdbc;

	private final CatalogService catalog;

	JdbcReservationStore(NamedParameterJdbcTemplate jdbc, CatalogService catalog) {
		this.jdbc = jdbc;
		this.catalog = catalog;
	}

	@Override
	public Optional<CartHold> held(UUID cartId) {
		record Row(UUID presentationId, int agencyId, int boxes, Instant expiresAt) {
		}
		List<Row> rows = jdbc.query("""
				select presentation_id, agency_id, boxes, expires_at from catalog.stock_reservation
				where cart_id = :cartId""", new MapSqlParameterSource("cartId", cartId),
				(rs, n) -> new Row(rs.getObject("presentation_id", UUID.class), rs.getInt("agency_id"),
						rs.getInt("boxes"), rs.getTimestamp("expires_at").toInstant()));
		if (rows.isEmpty()) {
			return Optional.empty();
		}
		Map<UUID, Integer> boxes = new HashMap<>();
		rows.forEach(row -> boxes.put(row.presentationId(), row.boxes()));
		Row first = rows.getFirst();
		return Optional.of(new CartHold(first.agencyId(), first.expiresAt(), boxes));
	}

	@Override
	public Set<UUID> visible(Set<UUID> presentationIds) {
		return catalog.visiblePresentations(presentationIds);
	}

	@Override
	public void lockStock(int agencyId, Set<UUID> presentationIds) {
		if (presentationIds.isEmpty()) {
			return;
		}
		jdbc.getJdbcOperations().queryForObject("select set_config('lock_timeout', ?, true)", String.class, LOCK_TIMEOUT);
		jdbc.queryForList("""
				select presentation_id from catalog.presentation_stock
				where agency_id = :agencyId and presentation_id in (:ids)
				order by agency_id, presentation_id
				for update""", new MapSqlParameterSource("agencyId", agencyId).addValue("ids", presentationIds),
				UUID.class);
	}

	@Override
	public Map<UUID, Integer> availableFor(UUID cartId, int agencyId, Set<UUID> presentationIds, Instant now) {
		Map<UUID, Integer> available = new HashMap<>();
		if (presentationIds.isEmpty()) {
			return available;
		}
		jdbc.query("""
				select st.presentation_id,
				       st.boxes_in_stock - coalesce((select sum(r.boxes) from catalog.stock_reservation r
				                                     where r.presentation_id = st.presentation_id
				                                       and r.agency_id = st.agency_id
				                                       and r.cart_id is distinct from :cartId
				                                       and (r.status = 'in_review' or r.expires_at > :now)), 0) as boxes
				from catalog.presentation_stock st
				where st.agency_id = :agencyId and st.presentation_id in (:ids)""",
				new MapSqlParameterSource("cartId", cartId).addValue("agencyId", agencyId)
					.addValue("ids", presentationIds)
					.addValue("now", Timestamp.from(now)),
				row -> {
					available.put(row.getObject("presentation_id", UUID.class), row.getInt("boxes"));
				});
		return available;
	}

	@Override
	public void replace(UUID cartId, UUID userId, CartHold hold, Instant now) {
		if (hold.boxes().isEmpty()) {
			release(cartId);
			return;
		}
		jdbc.update("delete from catalog.stock_reservation where cart_id = :cartId and presentation_id not in (:ids)",
				new MapSqlParameterSource("cartId", cartId).addValue("ids", hold.boxes().keySet()));
		List<SqlParameterSource> rows = new ArrayList<>();
		hold.boxes()
			.forEach((presentationId, boxes) -> rows
				.add(new MapSqlParameterSource("presentationId", presentationId).addValue("agencyId", hold.agencyId())
					.addValue("cartId", cartId)
					.addValue("userId", userId)
					.addValue("boxes", boxes)
					.addValue("expiresAt", Timestamp.from(hold.expiresAt()))
					.addValue("now", Timestamp.from(now))));
		jdbc.batchUpdate("""
				insert into catalog.stock_reservation (presentation_id, agency_id, cart_id, app_user_id, boxes, expires_at,
				  created_at, updated_at)
				values (:presentationId, :agencyId, :cartId, :userId, :boxes, :expiresAt, :now, :now)
				on conflict (cart_id, presentation_id) do update
				set agency_id = excluded.agency_id, boxes = excluded.boxes, expires_at = excluded.expires_at,
				    updated_at = excluded.updated_at""", rows.toArray(SqlParameterSource[]::new));
	}

	@Override
	public List<StockItem> release(UUID cartId) {
		return jdbc.query("""
				delete from catalog.stock_reservation where cart_id = :cartId returning agency_id, presentation_id""",
				new MapSqlParameterSource("cartId", cartId), STOCK_ITEM);
	}

	@Override
	public List<StockItem> release(UUID cartId, UUID presentationId) {
		return jdbc.query("""
				delete from catalog.stock_reservation where cart_id = :cartId and presentation_id = :presentationId
				returning agency_id, presentation_id""",
				new MapSqlParameterSource("cartId", cartId).addValue("presentationId", presentationId), STOCK_ITEM);
	}

	@Override
	public void moveToReview(UUID cartId, UUID quoteId, Instant now) {
		jdbc.update("""
				update catalog.stock_reservation
				set status = 'in_review', quote_id = :quoteId, cart_id = null, expires_at = null, in_review_since = :now,
				    updated_at = :now
				where cart_id = :cartId""",
				new MapSqlParameterSource("cartId", cartId).addValue("quoteId", quoteId)
					.addValue("now", Timestamp.from(now)));
	}

	@Override
	public void moveToCart(UUID quoteId, UUID cartId, Instant expiresAt, Instant now) {
		jdbc.update("""
				update catalog.stock_reservation
				set status = 'in_cart', cart_id = :cartId, quote_id = null, expires_at = :expiresAt,
				    in_review_since = null, updated_at = :now
				where quote_id = :quoteId""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("cartId", cartId)
					.addValue("expiresAt", Timestamp.from(expiresAt))
					.addValue("now", Timestamp.from(now)));
	}

	@Override
	public List<StockItem> releaseQuote(UUID quoteId) {
		return jdbc.query("""
				delete from catalog.stock_reservation where quote_id = :quoteId returning agency_id, presentation_id""",
				new MapSqlParameterSource("quoteId", quoteId), STOCK_ITEM);
	}

	@Override
	public void sellQuote(UUID quoteId, Instant now) {
		MapSqlParameterSource params = new MapSqlParameterSource("quoteId", quoteId).addValue("now", Timestamp.from(now));
		// Si una importación del ERP ya bajó el stock por debajo de lo apartado, queda en cero: el ERP manda
		jdbc.update("""
				update catalog.presentation_stock s
				set boxes_in_stock = greatest(s.boxes_in_stock - r.boxes, 0), updated_at = :now
				from (select presentation_id, agency_id, sum(boxes) as boxes from catalog.stock_reservation
				      where quote_id = :quoteId group by presentation_id, agency_id) r
				where s.presentation_id = r.presentation_id and s.agency_id = r.agency_id""", params);
		jdbc.update("delete from catalog.stock_reservation where quote_id = :quoteId", params);
	}

	@Override
	public List<StockItem> deleteExpired(Instant now) {
		return jdbc.query("""
				delete from catalog.stock_reservation where stock_reservation_id in (
				  select stock_reservation_id from catalog.stock_reservation
				  where status = 'in_cart' and expires_at <= :now
				  order by expires_at limit :limit
				  for update skip locked)
				returning agency_id, presentation_id""",
				new MapSqlParameterSource("now", Timestamp.from(now)).addValue("limit", EXPIRED_PER_PASS), STOCK_ITEM);
	}

}
