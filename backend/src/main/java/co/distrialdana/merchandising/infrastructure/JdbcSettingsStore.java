package co.distrialdana.merchandising.infrastructure;

import java.net.InetAddress;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import co.distrialdana.merchandising.application.SettingsStore;
import co.distrialdana.merchandising.domain.HolidayPolicy;
import co.distrialdana.merchandising.domain.MerchandisingSettings;
import co.distrialdana.merchandising.domain.Workday;
import co.distrialdana.security.AuditTrail;
import tools.jackson.databind.json.JsonMapper;

/** La configuración en PostgreSQL: la fila única y la jornada que no es de nadie en particular. */
@Repository
class JdbcSettingsStore implements SettingsStore {

	private static final String SELECT = """
			select cycle_reference_monday, holiday_policy::text as holiday_policy, version
			from merchandising.merchandising_setting""";

	private final NamedParameterJdbcTemplate jdbc;

	private final AuditTrail audit;

	private final JsonMapper json;

	JdbcSettingsStore(NamedParameterJdbcTemplate jdbc, AuditTrail audit, JsonMapper json) {
		this.jdbc = jdbc;
		this.audit = audit;
		this.json = json;
	}

	@Override
	public StoredSettings get() {
		return read(SELECT);
	}

	@Override
	public StoredSettings lock() {
		jdbc.getJdbcOperations().queryForObject("select set_config('lock_timeout', '5s', true)", String.class);
		return read(SELECT + " for update");
	}

	private StoredSettings read(String sql) {
		return jdbc.query(sql, (rs, n) -> new StoredSettings(
				new MerchandisingSettings(rs.getObject("cycle_reference_monday", LocalDate.class),
						HolidayPolicy.valueOf(rs.getString("holiday_policy").toUpperCase(Locale.ROOT)), workdays()),
				rs.getInt("version")))
			.stream()
			.findFirst()
			.orElseThrow(() -> new IllegalStateException("Falta la fila de merchandising_setting"));
	}

	private List<Workday> workdays() {
		return jdbc.query("""
				select day_of_week, starts_at, ends_at, target_visit_minutes from merchandising.workday
				where merchandiser_user_id is null""",
				(rs, n) -> new Workday(rs.getInt("day_of_week"), rs.getObject("starts_at", LocalTime.class),
						rs.getObject("ends_at", LocalTime.class), rs.getInt("target_visit_minutes")));
	}

	@Override
	public void save(MerchandisingSettings before, MerchandisingSettings after, UUID adminId, InetAddress ip,
			Instant now) {
		MapSqlParameterSource params = new MapSqlParameterSource("monday", after.cycleReferenceMonday())
			.addValue("policy", code(after.holidayPolicy()))
			.addValue("adminId", adminId)
			.addValue("now", Timestamp.from(now));
		jdbc.update("""
				update merchandising.merchandising_setting
				set cycle_reference_monday = :monday, holiday_policy = cast(:policy as merchandising.holiday_policy_enum),
				    version = version + 1, updated_by = :adminId, updated_at = :now""", params);
		jdbc.batchUpdate("""
				update merchandising.workday
				set starts_at = :startsAt, ends_at = :endsAt, target_visit_minutes = :target, updated_at = :now
				where merchandiser_user_id is null and day_of_week = :day""",
				after.workdays()
					.stream()
					.map(day -> new MapSqlParameterSource("day", day.dayOfWeek()).addValue("startsAt", day.startsAt())
						.addValue("endsAt", day.endsAt())
						.addValue("target", day.targetVisitMinutes())
						.addValue("now", Timestamp.from(now)))
					.toArray(SqlParameterSource[]::new));
		audit.record(adminId, "merchandising", "settings.update", "merchandising_setting", "1",
				json.writeValueAsString(snapshot(before)), json.writeValueAsString(snapshot(after)), ip);
	}

	private static Map<String, Object> snapshot(MerchandisingSettings settings) {
		return Map.of("cycleReferenceMonday", settings.cycleReferenceMonday().toString(), "holidayPolicy",
				code(settings.holidayPolicy()), "workdays",
				settings.workdays()
					.stream()
					.map(day -> Map.of("dayOfWeek", day.dayOfWeek(), "startsAt", day.startsAt().toString(), "endsAt",
							day.endsAt().toString(), "targetVisitMinutes", day.targetVisitMinutes()))
					.toList());
	}

	private static String code(HolidayPolicy policy) {
		return policy.name().toLowerCase(Locale.ROOT);
	}

}
