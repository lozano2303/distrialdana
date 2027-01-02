package co.distrialdana.merchandising.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import co.distrialdana.merchandising.application.RouteStore;
import co.distrialdana.merchandising.domain.BaseRoute;
import co.distrialdana.merchandising.domain.BaseRoute.Slot;
import co.distrialdana.merchandising.domain.RouteItem;
import co.distrialdana.merchandising.domain.RouteItemType;

/** Las rutas base en PostgreSQL (08-merchandising.dbml). */
@Repository
class JdbcRouteStore implements RouteStore {

	private static final String SELECT = """
			select version, updated_at, updated_by from merchandising.base_route where merchandiser_user_id = :userId""";

	private final NamedParameterJdbcTemplate jdbc;

	JdbcRouteStore(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public StoredRoute find(UUID merchandiserId) {
		return read(SELECT, merchandiserId);
	}

	@Override
	public Map<UUID, BaseRoute> findAll(Collection<UUID> merchandiserIds) {
		if (merchandiserIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, List<RouteItem>> items = new HashMap<>();
		jdbc.query("""
				select r.merchandiser_user_id, i.cycle_week, i.day_of_week, i.position, i.item_type::text as item_type,
				       i.duration_minutes, i.customer_id, i.task_text
				from merchandising.base_route r join merchandising.base_route_item i using (base_route_id)
				where r.merchandiser_user_id in (:userIds)""",
				new MapSqlParameterSource("userIds", Set.copyOf(merchandiserIds)), row -> {
					items.computeIfAbsent(row.getObject("merchandiser_user_id", UUID.class), id -> new ArrayList<>())
						.add(item(row));
				});
		return items.entrySet()
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, route -> new BaseRoute(route.getValue())));
	}

	@Override
	public StoredRoute lock(UUID merchandiserId) {
		jdbc.getJdbcOperations().queryForObject("select set_config('lock_timeout', '5s', true)", String.class);
		jdbc.update("""
				insert into merchandising.base_route (merchandiser_user_id) values (:userId)
				on conflict (merchandiser_user_id) do nothing""", new MapSqlParameterSource("userId", merchandiserId));
		return read(SELECT + " for update", merchandiserId);
	}

	private StoredRoute read(String sql, UUID merchandiserId) {
		return jdbc.query(sql, new MapSqlParameterSource("userId", merchandiserId), (rs, n) -> {
			BaseRoute route = findAll(Set.of(merchandiserId)).getOrDefault(merchandiserId, BaseRoute.EMPTY);
			return new StoredRoute(route, rs.getInt("version"), rs.getTimestamp("updated_at").toInstant(),
					rs.getObject("updated_by", UUID.class));
		}).stream().findFirst().orElse(StoredRoute.NEVER_SAVED);
	}

	@Override
	public void save(UUID merchandiserId, BaseRoute route, UUID editorId, Instant now) {
		MapSqlParameterSource params = new MapSqlParameterSource("userId", merchandiserId).addValue("editorId", editorId)
			.addValue("now", Timestamp.from(now));
		jdbc.update("""
				delete from merchandising.base_route_item where base_route_id =
				  (select base_route_id from merchandising.base_route where merchandiser_user_id = :userId)""", params);
		jdbc.update("""
				update merchandising.base_route set version = version + 1, updated_by = :editorId, updated_at = :now
				where merchandiser_user_id = :userId""", params);
		jdbc.batchUpdate("""
				insert into merchandising.base_route_item (base_route_id, cycle_week, day_of_week, position, item_type,
				  duration_minutes, customer_id, task_text, created_at)
				select base_route_id, :cycleWeek, :dayOfWeek, :position,
				  cast(:type as merchandising.route_item_type_enum), :minutes, cast(:customerId as uuid), :taskText, :now
				from merchandising.base_route where merchandiser_user_id = :userId""",
				route.items()
					.stream()
					.map(item -> new MapSqlParameterSource(params.getValues())
						.addValue("cycleWeek", item.slot().cycleWeek())
						.addValue("dayOfWeek", item.slot().dayOfWeek())
						.addValue("position", item.position())
						.addValue("type", item.type().name().toLowerCase(Locale.ROOT))
						.addValue("minutes", item.durationMinutes())
						.addValue("customerId", item.customerId())
						.addValue("taskText", item.taskText()))
					.toArray(SqlParameterSource[]::new));
	}

	@Override
	public Map<UUID, Set<UUID>> ownersByCustomer(Collection<UUID> customerIds) {
		Map<UUID, Set<UUID>> owners = new HashMap<>();
		if (customerIds.isEmpty()) {
			return owners;
		}
		jdbc.query("""
				select distinct i.customer_id, r.merchandiser_user_id
				from merchandising.base_route_item i join merchandising.base_route r using (base_route_id)
				where i.customer_id in (:customerIds)""",
				new MapSqlParameterSource("customerIds", Set.copyOf(customerIds)), row -> {
					owners.computeIfAbsent(row.getObject("customer_id", UUID.class), id -> new HashSet<>())
						.add(row.getObject("merchandiser_user_id", UUID.class));
				});
		return owners;
	}

	private static RouteItem item(ResultSet rs) throws SQLException {
		return new RouteItem(new Slot(rs.getInt("cycle_week"), rs.getInt("day_of_week")), rs.getInt("position"),
				RouteItemType.valueOf(rs.getString("item_type").toUpperCase(Locale.ROOT)), rs.getInt("duration_minutes"),
				rs.getObject("customer_id", UUID.class), rs.getString("task_text"));
	}

}
