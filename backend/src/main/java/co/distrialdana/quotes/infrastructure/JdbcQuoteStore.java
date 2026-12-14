package co.distrialdana.quotes.infrastructure;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import co.distrialdana.quotes.application.QuoteStore;
import co.distrialdana.quotes.domain.CancelMotive;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteActivity;
import co.distrialdana.quotes.domain.QuoteItem;
import co.distrialdana.quotes.domain.QuoteStatus;

/** Las cotizaciones en PostgreSQL (07-quotes.dbml). */
@Repository
class JdbcQuoteStore implements QuoteStore {

	private static final String SELECT = """
			select q.quote_id, q.quote_number, s.code as status, q.customer_id, q.agency_id, q.requested_at,
			       q.cancel_reason, q.cancelled_at, q.version
			from quotes.quote q join quotes.quote_status s on s.quote_status_id = q.quote_status_id
			where q.requested_by = :userId""";

	private static final String OF_STATUS = " and (cast(:status as varchar) is null or s.code = :status)";

	private final NamedParameterJdbcTemplate jdbc;

	JdbcQuoteStore(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public QuoteActivity activity(UUID userId, Instant dayStart) {
		MapSqlParameterSource params = new MapSqlParameterSource("userId", userId).addValue("dayStart",
				Timestamp.from(dayStart));
		Map<UUID, Integer> boxes = new HashMap<>();
		jdbc.query("""
				select i.presentation_id, sum(i.boxes) as boxes
				from quotes.quote q
				join quotes.quote_status s on s.quote_status_id = q.quote_status_id
				join quotes.quote_item i on i.quote_id = q.quote_id
				where q.requested_by = :userId and s.code in ('in_review', 'priced')
				group by i.presentation_id""", params, row -> {
			boxes.put(row.getObject("presentation_id", UUID.class), row.getInt("boxes"));
		});
		return jdbc.queryForObject("""
				select count(*) filter (where s.code in ('in_review', 'priced')) as open,
				       count(*) filter (where q.cancel_reason = 'customer_request' and q.cancelled_at >= :dayStart)
				         as cancelled
				from quotes.quote q join quotes.quote_status s on s.quote_status_id = q.quote_status_id
				where q.requested_by = :userId""", params,
				(rs, n) -> new QuoteActivity(rs.getInt("open"), rs.getInt("cancelled"), boxes));
	}

	@Override
	public Quote create(UUID userId, UUID customerId, int agencyId, List<NewItem> items, int year, Instant now) {
		MapSqlParameterSource params = new MapSqlParameterSource("userId", userId).addValue("customerId", customerId)
			.addValue("agencyId", agencyId)
			.addValue("sequence", "quotes.quote_number_" + year + "_seq")
			.addValue("prefix", "COT-" + year + "-")
			.addValue("now", Timestamp.from(now));
		UUID quoteId = jdbc.queryForObject("""
				insert into quotes.quote (quote_number, quote_status_id, customer_id, requested_by, agency_id,
				  requested_at, created_at, updated_at)
				values (:prefix || lpad(cast(nextval(cast(:sequence as regclass)) as varchar), 6, '0'),
				  (select quote_status_id from quotes.quote_status where code = 'in_review'), :customerId, :userId,
				  :agencyId, :now, :now, :now)
				returning quote_id""", params, UUID.class);
		jdbc.batchUpdate("""
				insert into quotes.quote_item (quote_id, presentation_id, reference, description, units_per_box, boxes,
				  created_at, updated_at)
				values (:quoteId, :presentationId, :reference, :description, :unitsPerBox, :boxes, :now, :now)""",
				items.stream()
					.map(item -> new MapSqlParameterSource("quoteId", quoteId)
						.addValue("presentationId", item.product().presentationId())
						.addValue("reference", item.product().reference())
						.addValue("description", item.product().productName())
						.addValue("unitsPerBox", item.product().unitsPerBox())
						.addValue("boxes", item.boxes())
						.addValue("now", Timestamp.from(now)))
					.toArray(SqlParameterSource[]::new));
		addToHistory(quoteId, userId, now);
		return find(userId, quoteId).orElseThrow();
	}

	@Override
	public Optional<Quote> find(UUID userId, UUID quoteId) {
		return read(SELECT + " and q.quote_id = :quoteId",
				new MapSqlParameterSource("userId", userId).addValue("quoteId", quoteId))
			.stream()
			.findFirst();
	}

	@Override
	public Optional<Quote> lock(UUID userId, UUID quoteId) {
		jdbc.getJdbcOperations().queryForObject("select set_config('lock_timeout', '5s', true)", String.class);
		MapSqlParameterSource params = new MapSqlParameterSource("userId", userId).addValue("quoteId", quoteId);
		// Primero el bloqueo y después la lectura: así se ve lo que dejó quien la tenía bloqueada
		jdbc.queryForList("""
				select quote_id from quotes.quote where quote_id = :quoteId and requested_by = :userId for update""",
				params, UUID.class);
		return find(userId, quoteId);
	}

	@Override
	public List<Quote> list(UUID userId, QuoteStatus status, int page, int size) {
		return read(SELECT + OF_STATUS + " order by q.created_at desc, q.quote_id desc limit :limit offset :offset",
				ofStatus(userId, status).addValue("limit", size).addValue("offset", (long) page * size));
	}

	@Override
	public long count(UUID userId, QuoteStatus status) {
		Long count = jdbc.queryForObject("""
				select count(*) from quotes.quote q join quotes.quote_status s on s.quote_status_id = q.quote_status_id
				where q.requested_by = :userId""" + OF_STATUS, ofStatus(userId, status), Long.class);
		return count == null ? 0 : count;
	}

	private static MapSqlParameterSource ofStatus(UUID userId, QuoteStatus status) {
		return new MapSqlParameterSource("userId", userId).addValue("status",
				status == null ? null : status.name().toLowerCase(Locale.ROOT));
	}

	@Override
	public void cancelByCustomer(UUID quoteId, UUID userId, CancelMotive motive, Instant now) {
		jdbc.update("""
				update quotes.quote
				set quote_status_id = (select quote_status_id from quotes.quote_status where code = 'cancelled'),
				    cancel_reason = 'customer_request',
				    customer_cancel_motive = cast(:motive as quotes.customer_cancel_motive_enum),
				    cancelled_by = :userId, cancelled_at = :now, version = version + 1, updated_at = :now
				where quote_id = :quoteId""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("userId", userId)
					.addValue("motive", motive == null ? null : motive.name().toLowerCase(Locale.ROOT))
					.addValue("now", Timestamp.from(now)));
		addToHistory(quoteId, userId, now);
	}

	/** Anota el estado en que acaba de quedar. */
	private void addToHistory(UUID quoteId, UUID changedBy, Instant now) {
		jdbc.update("""
				insert into quotes.quote_status_history (quote_id, quote_status_id, changed_by, created_at)
				select quote_id, quote_status_id, :changedBy, :now from quotes.quote where quote_id = :quoteId""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("changedBy", changedBy)
					.addValue("now", Timestamp.from(now)));
	}

	private List<Quote> read(String sql, MapSqlParameterSource params) {
		record Row(UUID quoteId, String number, QuoteStatus status, UUID customerId, int agencyId, Instant requestedAt,
				String cancelReason, Timestamp cancelledAt, long version) {
		}
		List<Row> rows = jdbc.query(sql, params,
				(rs, n) -> new Row(rs.getObject("quote_id", UUID.class), rs.getString("quote_number"),
						QuoteStatus.valueOf(rs.getString("status").toUpperCase(Locale.ROOT)),
						rs.getObject("customer_id", UUID.class), rs.getInt("agency_id"),
						rs.getTimestamp("requested_at").toInstant(), rs.getString("cancel_reason"),
						rs.getTimestamp("cancelled_at"), rs.getLong("version")));
		Map<UUID, List<QuoteItem>> items = items(rows.stream().map(Row::quoteId).toList());
		return rows.stream()
			.map(row -> new Quote(row.quoteId(), row.number(), row.status(), row.customerId(), row.agencyId(),
					row.requestedAt(), row.cancelReason(),
					row.cancelledAt() == null ? null : row.cancelledAt().toInstant(),
					items.getOrDefault(row.quoteId(), List.of()), row.version()))
			.toList();
	}

	private Map<UUID, List<QuoteItem>> items(List<UUID> quoteIds) {
		if (quoteIds.isEmpty()) {
			return Map.of();
		}
		record Row(UUID quoteId, QuoteItem item) {
		}
		return jdbc.query("""
				select quote_id, quote_item_id, presentation_id, reference, description, units_per_box, boxes
				from quotes.quote_item where quote_id in (:ids) order by quote_item_id""",
				new MapSqlParameterSource("ids", quoteIds),
				(rs, n) -> new Row(rs.getObject("quote_id", UUID.class),
						new QuoteItem(rs.getLong("quote_item_id"), rs.getObject("presentation_id", UUID.class),
								rs.getString("reference"), rs.getString("description"), rs.getInt("units_per_box"),
								rs.getInt("boxes"))))
			.stream()
			.collect(Collectors.groupingBy(Row::quoteId, Collectors.mapping(Row::item, Collectors.toList())));
	}

}
