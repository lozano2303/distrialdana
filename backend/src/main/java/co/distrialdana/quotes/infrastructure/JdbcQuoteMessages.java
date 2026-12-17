package co.distrialdana.quotes.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import co.distrialdana.quotes.application.QuoteMessages;
import co.distrialdana.quotes.domain.ChatMessage;
import co.distrialdana.quotes.domain.ChatMessage.Sender;

/** Los mensajes del chat en PostgreSQL (07-quotes.dbml, quote_message). */
@Repository
class JdbcQuoteMessages implements QuoteMessages {

	private static final String COLUMNS = """
			select quote_message_id, quote_id, sender_type, sender_app_user_id, body, quick_action, read_at, created_at
			from quotes.quote_message""";

	private final NamedParameterJdbcTemplate jdbc;

	JdbcQuoteMessages(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public ChatMessage add(UUID quoteId, Sender sender, UUID senderId, String body, String quickAction, Instant now) {
		UUID id = jdbc.queryForObject("""
				insert into quotes.quote_message (quote_id, sender_type, sender_app_user_id, body, quick_action, created_at)
				values (:quoteId, cast(:sender as quotes.message_sender_enum), :senderId, :body, :quickAction, :now)
				returning quote_message_id""", new MapSqlParameterSource("quoteId", quoteId)
			.addValue("sender", sender.code())
			.addValue("senderId", senderId)
			.addValue("body", body)
			.addValue("quickAction", quickAction)
			.addValue("now", Timestamp.from(now)), UUID.class);
		return new ChatMessage(id, quoteId, sender, senderId, body, quickAction, null, now);
	}

	@Override
	public Optional<ChatMessage> find(UUID messageId) {
		return jdbc.query(COLUMNS + " where quote_message_id = :id", new MapSqlParameterSource("id", messageId),
				JdbcQuoteMessages::message)
			.stream()
			.findFirst();
	}

	@Override
	public List<ChatMessage> page(UUID quoteId, Instant afterAt, UUID afterId, int limit) {
		return jdbc.query(COLUMNS + """
				 where quote_id = :quoteId
				  and (cast(:afterAt as timestamptz) is null
				       or (created_at, quote_message_id) < (cast(:afterAt as timestamptz), cast(:afterId as uuid)))
				order by created_at desc, quote_message_id desc
				limit :limit""", new MapSqlParameterSource("quoteId", quoteId)
			.addValue("afterAt", afterAt == null ? null : Timestamp.from(afterAt))
			.addValue("afterId", afterId)
			.addValue("limit", limit), JdbcQuoteMessages::message);
	}

	@Override
	public Optional<Instant> unansweredSince(UUID quoteId, UUID advisorId, Instant since) {
		return Optional.ofNullable(jdbc.queryForObject("""
				select min(m.created_at) from quotes.quote_message m
				where m.quote_id = :quoteId and m.sender_type = 'advisor' and m.sender_app_user_id = :advisorId
				  and m.created_at >= :since
				  and not exists (select 1 from quotes.quote_message answer
				                  where answer.quote_id = m.quote_id and answer.sender_type = 'customer'
				                    and (answer.created_at, answer.quote_message_id) > (m.created_at, m.quote_message_id))""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("advisorId", advisorId)
					.addValue("since", Timestamp.from(since)),
				Timestamp.class)).map(Timestamp::toInstant);
	}

	@Override
	public int markRead(UUID quoteId, Sender from, Instant now) {
		return jdbc.update("""
				update quotes.quote_message set read_at = :now
				where quote_id = :quoteId and sender_type = cast(:from as quotes.message_sender_enum) and read_at is null""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("from", from.code())
					.addValue("now", Timestamp.from(now)));
	}

	@Override
	public List<ChatMessage> lockUnnotified(Instant before, int limit) {
		return jdbc.query(COLUMNS + """
				 where read_at is null and notified_at is null and sender_type <> 'system' and created_at <= :before
				order by created_at
				limit :limit
				for update skip locked""", new MapSqlParameterSource("before", Timestamp.from(before))
			.addValue("limit", limit), JdbcQuoteMessages::message);
	}

	@Override
	public boolean noticePending(UUID quoteId, Sender from) {
		return Boolean.TRUE.equals(jdbc.queryForObject("""
				select exists (select 1 from quotes.quote_message
				  where quote_id = :quoteId and sender_type = cast(:from as quotes.message_sender_enum)
				    and notified_at is not null and read_at is null)""",
				new MapSqlParameterSource("quoteId", quoteId).addValue("from", from.code()), Boolean.class));
	}

	@Override
	public void markNotified(Collection<UUID> messageIds, Instant now) {
		if (messageIds.isEmpty()) {
			return;
		}
		jdbc.update("update quotes.quote_message set notified_at = :now where quote_message_id in (:ids)",
				new MapSqlParameterSource("ids", messageIds).addValue("now", Timestamp.from(now)));
	}

	private static ChatMessage message(ResultSet rs, int row) throws SQLException {
		Timestamp readAt = rs.getTimestamp("read_at");
		return new ChatMessage(rs.getObject("quote_message_id", UUID.class), rs.getObject("quote_id", UUID.class),
				Sender.valueOf(rs.getString("sender_type").toUpperCase(Locale.ROOT)),
				rs.getObject("sender_app_user_id", UUID.class), rs.getString("body"), rs.getString("quick_action"),
				readAt == null ? null : readAt.toInstant(), rs.getTimestamp("created_at").toInstant());
	}

}
