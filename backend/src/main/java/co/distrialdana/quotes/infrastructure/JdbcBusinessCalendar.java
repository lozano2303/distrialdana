package co.distrialdana.quotes.infrastructure;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import co.distrialdana.platform.ColombianHolidays;
import co.distrialdana.quotes.application.BusinessCalendar;
import co.distrialdana.quotes.domain.WorkingHours;
import co.distrialdana.quotes.domain.WorkingHours.Shift;

/**
 * El horario de {@code quotes.business_hours}: si la agencia tiene filas propias, mandan las suyas; si no, las que no
 * tienen agencia. No cuentan los festivos de Colombia ni los días de {@code quotes.non_working_day}.
 */
@Repository
class JdbcBusinessCalendar implements BusinessCalendar {

	private final NamedParameterJdbcTemplate jdbc;

	JdbcBusinessCalendar(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	private record Row(boolean own, DayOfWeek day, Shift shift) {
	}

	@Override
	public WorkingHours of(int agencyId) {
		List<Row> rows = jdbc.query("""
				select agency_id is not null as own, day_of_week, opens_at, closes_at from quotes.business_hours
				where agency_id = :agencyId or agency_id is null""", new MapSqlParameterSource("agencyId", agencyId),
				(rs, n) -> new Row(rs.getBoolean("own"), DayOfWeek.of(rs.getInt("day_of_week")),
						new Shift(rs.getObject("opens_at", LocalTime.class), rs.getObject("closes_at", LocalTime.class))));
		boolean ownHours = rows.stream().anyMatch(Row::own);
		Map<DayOfWeek, List<Shift>> week = rows.stream()
			.filter(row -> row.own() == ownHours)
			.collect(Collectors.groupingBy(Row::day, Collectors.mapping(Row::shift, Collectors.toList())));
		Set<LocalDate> closed = Set.copyOf(jdbc.getJdbcOperations()
			.queryForList("select day from quotes.non_working_day", LocalDate.class));
		return new WorkingHours(week, day -> ColombianHolidays.isHoliday(day) || closed.contains(day));
	}

}
