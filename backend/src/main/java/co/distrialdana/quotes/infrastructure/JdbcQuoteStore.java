package co.distrialdana.quotes.infrastructure;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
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
import co.distrialdana.quotes.domain.AdvisorCancelReason;
import co.distrialdana.quotes.domain.CancelMotive;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteActivity;
import co.distrialdana.quotes.domain.QuoteItem;
import co.distrialdana.quotes.domain.QuotePricing.Priced;
import co.distrialdana.quotes.domain.QuoteStatus;

/** Las cotizaciones en PostgreSQL (07-quotes.dbml). */
@Repository
class JdbcQuoteStore implements QuoteStore {

	private static final String COLUMNS = """
			select q.quote_id, q.quote_number, s.code as status, q.customer_id, q.requested_by, q.agency_id,
			       q.requested_at, q.advisor_id, q.taken_at, q.priced_at, q.subtotal_amount, q.tax_amount,
			       q.total_amount, q.tax_rate, q.cancel_reason, q.cancelled_at, q.returned_at, q.version, q.next_reminder_at,
			       q.reminders_sent, q.review_expires_at, q.offer_reminder_at, q.offer_expires_at
			from quotes.quote q join quotes.quote_status s on s.quote_status_id = q.quote_status_id
			""";

	private static final String SELECT = COLUMNS + " where q.requested_by = :userId";

	private static final String OF_STATUS = " and (cast(:status as varchar) is null or s.code = :status)";

	private static final String PENDING = "\n" + """
			 where q.advisor_id is null and s.code = 'in_review'
			   and (cast(:agencyId as integer) is null or q.agency_id = :agencyId)""";

	/** Cada plazo se pone en null al salir del estado que lo usa. */
	private static final String NO_DEADLINES = " next_reminder_at = null, review_expires_at = null,"
			+ " offer_reminder_at = null, offer_expires_at = null ";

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
		addToHistory(quoteId, userId, null, now);
		return find(userId, quoteId).orElseThrow();
	}

	@Override
	public Optional<Quote> find(UUID userId, UUID quoteId) {
		return first(read(SELECT + " and q.quote_id = :quoteId",
				new MapSqlParameterSource("userId", userId).addValue("quoteId", quoteId)));
	}

	@Override
	public Optional<Quote> lock(UUID userId, UUID quoteId) {
		lockRow("select quote_id from quotes.quote where quote_id = :quoteId and requested_by = :userId for update",
				new MapSqlParameterSource("userId", userId).addValue("quoteId", quoteId));
		return find(userId, quoteId);
	}

	@Override
	public List<Quote> list(UUID userId, QuoteStatus status, int page, int size) {
		return read(SELECT + OF_STATUS + " order by q.created_at desc, q.quote_id desc limit :limit offset :offset",
				ofStatus(userId, status).addValue("limit", size).addValue("offset", (long) page * size));
	}

	@Override
	public long count(UUID userId, QuoteStatus status) {
		return count("""
				select count(*) from quotes.quote q join quotes.quote_status s on s.quote_status_id = q.quote_status_id
				where q.requested_by = :userId""" + OF_STATUS, ofStatus(userId, status));
	}

	private static MapSqlParameterSource ofStatus(UUID userId, QuoteStatus status) {
		return new MapSqlParameterSource("userId", userId).addValue("status",
				status == null ? null : status.name().toLowerCase(Locale.ROOT));
	}

	@Override
	public void markOrdered(UUID quoteId, UUID userId, Instant now) {
		jdbc.update("""
				update quotes.quote
				set quote_status_id = (select quote_status_id from quotes.quote_status where code = 'ordered'),
				    version = version + 1, updated_at = :now, """ + NO_DEADLINES + """
				where quote_id = :quoteId""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("now", Timestamp.from(now)));
		addToHistory(quoteId, userId, null, now);
	}

	@Override
	public void touch(UUID quoteId, Instant now) {
		jdbc.update("update quotes.quote set version = version + 1, updated_at = :now where quote_id = :quoteId",
				new MapSqlParameterSource("quoteId", quoteId).addValue("now", Timestamp.from(now)));
	}

	@Override
	public void cancelByCustomer(UUID quoteId, UUID userId, CancelMotive motive, Instant now) {
		jdbc.update("""
				update quotes.quote
				set quote_status_id = (select quote_status_id from quotes.quote_status where code = 'cancelled'),
				    cancel_reason = 'customer_request',
				    customer_cancel_motive = cast(:motive as quotes.customer_cancel_motive_enum),
				    cancelled_by = :userId, cancelled_at = :now, version = version + 1, updated_at = :now,
				    """ + NO_DEADLINES + """
				where quote_id = :quoteId""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("userId", userId)
					.addValue("motive", motive == null ? null : motive.name().toLowerCase(Locale.ROOT))
					.addValue("now", Timestamp.from(now)));
		addToHistory(quoteId, userId, null, now);
	}

	@Override
	public void cancelByAdvisor(UUID quoteId, UUID advisorId, AdvisorCancelReason reason, Instant now) {
		jdbc.update("""
				update quotes.quote
				set quote_status_id = (select quote_status_id from quotes.quote_status where code = 'cancelled'),
				    cancel_reason = cast(:reason as quotes.quote_cancel_reason_enum), cancelled_by = :advisorId,
				    cancelled_at = :now, version = version + 1, updated_at = :now, """ + NO_DEADLINES + """
				where quote_id = :quoteId""", new MapSqlParameterSource("quoteId", quoteId).addValue("advisorId", advisorId)
			.addValue("reason", reason.code())
			.addValue("now", Timestamp.from(now)));
		addToHistory(quoteId, advisorId, null, now);
	}

	@Override
	public void returnToCart(UUID quoteId, UUID userId, Instant now) {
		jdbc.update("""
				update quotes.quote
				set quote_status_id = (select quote_status_id from quotes.quote_status where code = 'returned_to_cart'),
				    returned_at = :now, version = version + 1, updated_at = :now,
				    """ + NO_DEADLINES + """
				where quote_id = :quoteId""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("now", Timestamp.from(now)));
		addToHistory(quoteId, userId, null, now);
	}

	// ------------------------------------------------------------------ el personal

	@Override
	public Optional<Quote> findAny(UUID quoteId) {
		return first(read(COLUMNS + " where q.quote_id = :quoteId", new MapSqlParameterSource("quoteId", quoteId)));
	}

	@Override
	public Optional<Quote> lockAny(UUID quoteId) {
		lockRow("select quote_id from quotes.quote where quote_id = :quoteId for update",
				new MapSqlParameterSource("quoteId", quoteId));
		return findAny(quoteId);
	}

	@Override
	public List<Quote> pending(Integer agencyId, int page, int size) {
		return read(COLUMNS + PENDING + " order by q.requested_at, q.quote_id limit :limit offset :offset",
				new MapSqlParameterSource("agencyId", agencyId).addValue("limit", size)
					.addValue("offset", (long) page * size));
	}

	@Override
	public long countPending(Integer agencyId) {
		return count("""
				select count(*) from quotes.quote q join quotes.quote_status s on s.quote_status_id = q.quote_status_id"""
				+ PENDING, new MapSqlParameterSource("agencyId", agencyId));
	}

	@Override
	public List<Quote> takenBy(UUID advisorId, int page, int size) {
		return read(COLUMNS + "\n" + """
				 where q.advisor_id = :advisorId
				order by case s.code when 'in_review' then 0 when 'priced' then 1 else 2 end, q.requested_at desc,
				         q.quote_id
				limit :limit offset :offset""", new MapSqlParameterSource("advisorId", advisorId).addValue("limit", size)
			.addValue("offset", (long) page * size));
	}

	@Override
	public long countTakenBy(UUID advisorId) {
		return count("select count(*) from quotes.quote where advisor_id = :advisorId",
				new MapSqlParameterSource("advisorId", advisorId));
	}

	@Override
	public boolean take(UUID quoteId, UUID advisorId, Integer agencyId, Instant now) {
		return jdbc.update("""
				update quotes.quote q
				set advisor_id = :advisorId, taken_at = :now, version = version + 1, updated_at = :now
				where q.quote_id = :quoteId and q.advisor_id is null
				  and q.quote_status_id = (select quote_status_id from quotes.quote_status where code = 'in_review')
				  and (cast(:agencyId as integer) is null or q.agency_id = :agencyId)""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("advisorId", advisorId)
					.addValue("agencyId", agencyId)
					.addValue("now", Timestamp.from(now))) == 1;
	}

	@Override
	public void release(UUID quoteId, UUID advisorId, Instant now) {
		jdbc.update("""
				update quotes.quote
				set advisor_id = null, taken_at = null, version = version + 1, updated_at = :now
				where quote_id = :quoteId""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("now", Timestamp.from(now)));
		addToHistory(quoteId, advisorId, "Devuelta a pendientes", now);
	}

	@Override
	public void price(UUID quoteId, UUID advisorId, Priced priced, Instant now) {
		jdbc.batchUpdate("""
				update quotes.quote_item set price_per_box = :price, line_total = :lineTotal, updated_at = :now
				where quote_item_id = :itemId and quote_id = :quoteId""",
				priced.pricesPerBox()
					.entrySet()
					.stream()
					.map(price -> new MapSqlParameterSource("itemId", price.getKey()).addValue("quoteId", quoteId)
						.addValue("price", price.getValue())
						.addValue("lineTotal", priced.lineTotals().get(price.getKey()))
						.addValue("now", Timestamp.from(now)))
					.toArray(SqlParameterSource[]::new));
		jdbc.update("""
				update quotes.quote
				set quote_status_id = (select quote_status_id from quotes.quote_status where code = 'priced'),
				    priced_at = :now, subtotal_amount = :subtotal, tax_amount = :tax, total_amount = :total,
				    tax_rate = :taxRate, version = version + 1, updated_at = :now
				where quote_id = :quoteId""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("subtotal", priced.subtotal())
					.addValue("tax", priced.tax())
					.addValue("total", priced.total())
					.addValue("taxRate", priced.taxRate())
					.addValue("now", Timestamp.from(now)));
		addToHistory(quoteId, advisorId, null, now);
	}

	// ------------------------------------------------------------------ los plazos

	@Override
	public void startReview(UUID quoteId, Instant reminderAt, Instant expiresAt) {
		jdbc.update("""
				update quotes.quote
				set next_reminder_at = :reminderAt, reminders_sent = 0, review_expires_at = :expiresAt
				where quote_id = :quoteId""", new MapSqlParameterSource("quoteId", quoteId)
			.addValue("reminderAt", Timestamp.from(reminderAt))
			.addValue("expiresAt", Timestamp.from(expiresAt)));
	}

	@Override
	public void startOffer(UUID quoteId, Instant reminderAt, Instant expiresAt) {
		jdbc.update("""
				update quotes.quote
				set next_reminder_at = null, review_expires_at = null, offer_reminder_at = :reminderAt,
				    offer_reminder_sent = false, offer_expires_at = :expiresAt
				where quote_id = :quoteId""", new MapSqlParameterSource("quoteId", quoteId)
			.addValue("reminderAt", Timestamp.from(reminderAt))
			.addValue("expiresAt", Timestamp.from(expiresAt)));
	}

	@Override
	public Optional<Quote> lockWithoutDeadlines() {
		return lockSkipping("""
				select q.quote_id from quotes.quote q join quotes.quote_status s on s.quote_status_id = q.quote_status_id
				where (s.code = 'in_review' and q.review_expires_at is null)
				   or (s.code = 'priced' and q.offer_expires_at is null)
				limit 1 for update of q skip locked""", new MapSqlParameterSource());
	}

	@Override
	public Optional<Quote> lockDue(Due due, Instant now) {
		String column = switch (due) {
			case REVIEW_EXPIRY -> "review_expires_at";
			case OFFER_EXPIRY -> "offer_expires_at";
			case REVIEW_REMINDER -> "next_reminder_at";
			case OFFER_REMINDER -> "offer_reminder_at";
		};
		return lockSkipping("select quote_id from quotes.quote where " + column + " <= :now order by " + column
				+ " limit 1 for update skip locked", new MapSqlParameterSource("now", Timestamp.from(now)));
	}

	private Optional<Quote> lockSkipping(String sql, MapSqlParameterSource params) {
		List<UUID> ids = jdbc.queryForList(sql, params, UUID.class);
		return ids.isEmpty() ? Optional.empty() : findAny(ids.getFirst());
	}

	@Override
	public void reminded(UUID quoteId, Instant nextReminderAt) {
		jdbc.update("""
				update quotes.quote set reminders_sent = reminders_sent + 1, next_reminder_at = :next
				where quote_id = :quoteId""", new MapSqlParameterSource("quoteId", quoteId).addValue("next",
				nextReminderAt == null ? null : Timestamp.from(nextReminderAt)));
	}

	@Override
	public void offerReminded(UUID quoteId) {
		jdbc.update("""
				update quotes.quote set offer_reminder_at = null, offer_reminder_sent = true
				where quote_id = :quoteId""", new MapSqlParameterSource("quoteId", quoteId));
	}

	@Override
	public void expire(UUID quoteId, String reason, String note, Instant now) {
		jdbc.update("""
				update quotes.quote
				set quote_status_id = (select quote_status_id from quotes.quote_status where code = 'cancelled'),
				    cancel_reason = cast(:reason as quotes.quote_cancel_reason_enum), cancelled_by = null,
				    cancelled_at = :now, version = version + 1, updated_at = :now, """ + NO_DEADLINES + """
				where quote_id = :quoteId""", new MapSqlParameterSource("quoteId", quoteId).addValue("reason", reason)
			.addValue("now", Timestamp.from(now)));
		addToHistory(quoteId, null, note, now);
	}

	@Override
	public void stopDeadlines(UUID quoteId) {
		jdbc.update("update quotes.quote set " + NO_DEADLINES + " where quote_id = :quoteId",
				new MapSqlParameterSource("quoteId", quoteId));
	}

	// ------------------------------------------------------------------ lectura

	private void lockRow(String sql, MapSqlParameterSource params) {
		jdbc.getJdbcOperations().queryForObject("select set_config('lock_timeout', '5s', true)", String.class);
		// Primero el bloqueo y después la lectura: así se ve lo que dejó quien la tenía bloqueada
		jdbc.queryForList(sql, params, UUID.class);
	}

	private long count(String sql, MapSqlParameterSource params) {
		Long count = jdbc.queryForObject(sql, params, Long.class);
		return count == null ? 0 : count;
	}

	/** Anota el estado en que acaba de quedar. */
	private void addToHistory(UUID quoteId, UUID changedBy, String note, Instant now) {
		jdbc.update("""
				insert into quotes.quote_status_history (quote_id, quote_status_id, changed_by, note, created_at)
				select quote_id, quote_status_id, :changedBy, :note, :now from quotes.quote where quote_id = :quoteId""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("changedBy", changedBy)
					.addValue("note", note)
					.addValue("now", Timestamp.from(now)));
	}

	private static Optional<Quote> first(List<Quote> quotes) {
		return quotes.stream().findFirst();
	}

	private List<Quote> read(String sql, MapSqlParameterSource params) {
		List<Quote> rows = jdbc.query(sql, params, (rs, n) -> row(rs));
		Map<UUID, List<QuoteItem>> items = items(rows.stream().map(Quote::quoteId).toList());
		return rows.stream()
			.map(row -> new Quote(row.quoteId(), row.number(), row.status(), row.customerId(), row.requestedBy(),
					row.agencyId(), row.requestedAt(), row.advisorId(), row.takenAt(), row.pricedAt(), row.amounts(),
					row.cancelReason(), row.cancelledAt(), row.returnedAt(), items.getOrDefault(row.quoteId(), List.of()),
					row.version(), row.deadlines()))
			.toList();
	}

	/** La fila sin sus renglones. */
	private static Quote row(ResultSet rs) throws SQLException {
		BigDecimal total = rs.getBigDecimal("total_amount");
		return new Quote(rs.getObject("quote_id", UUID.class), rs.getString("quote_number"),
				QuoteStatus.valueOf(rs.getString("status").toUpperCase(Locale.ROOT)),
				rs.getObject("customer_id", UUID.class), rs.getObject("requested_by", UUID.class),
				rs.getInt("agency_id"), instant(rs, "requested_at"), rs.getObject("advisor_id", UUID.class),
				instant(rs, "taken_at"), instant(rs, "priced_at"),
				total == null ? null
						: new Quote.Amounts(rs.getBigDecimal("subtotal_amount"), rs.getBigDecimal("tax_amount"), total,
								rs.getBigDecimal("tax_rate")),
				rs.getString("cancel_reason"), instant(rs, "cancelled_at"), instant(rs, "returned_at"), List.of(),
				rs.getLong("version"),
				new Quote.Deadlines(instant(rs, "next_reminder_at"), rs.getInt("reminders_sent"),
						instant(rs, "review_expires_at"), instant(rs, "offer_reminder_at"),
						instant(rs, "offer_expires_at")));
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp value = rs.getTimestamp(column);
		return value == null ? null : value.toInstant();
	}

	private Map<UUID, List<QuoteItem>> items(List<UUID> quoteIds) {
		if (quoteIds.isEmpty()) {
			return Map.of();
		}
		record Row(UUID quoteId, QuoteItem item) {
		}
		return jdbc.query("""
				select quote_id, quote_item_id, presentation_id, reference, description, units_per_box, boxes,
				       price_per_box, line_total
				from quotes.quote_item where quote_id in (:ids) order by quote_item_id""",
				new MapSqlParameterSource("ids", quoteIds),
				(rs, n) -> new Row(rs.getObject("quote_id", UUID.class),
						new QuoteItem(rs.getLong("quote_item_id"), rs.getObject("presentation_id", UUID.class),
								rs.getString("reference"), rs.getString("description"), rs.getInt("units_per_box"),
								rs.getInt("boxes"), rs.getBigDecimal("price_per_box"),
								rs.getBigDecimal("line_total"))))
			.stream()
			.collect(Collectors.groupingBy(Row::quoteId, Collectors.mapping(Row::item, Collectors.toList())));
	}

}
