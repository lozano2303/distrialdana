package co.distrialdana.quotes.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import co.distrialdana.quotes.domain.WorkingHours.Shift;

/** Los plazos se cuentan en minutos de horario laboral (12-ux-ui/quote-deadlines.md#el-horario-laboral). */
class WorkingHoursTests {

	private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

	private static final List<Shift> WEEKDAY = List.of(new Shift(LocalTime.of(7, 30), LocalTime.of(11, 30)),
			new Shift(LocalTime.of(13, 30), LocalTime.of(17, 0)));

	/** El horario propuesto, con el 8 de diciembre de festivo y el 23 de diciembre de cierre. */
	private final WorkingHours hours = new WorkingHours(Map.of(DayOfWeek.MONDAY, WEEKDAY, DayOfWeek.TUESDAY, WEEKDAY,
			DayOfWeek.WEDNESDAY, WEEKDAY, DayOfWeek.THURSDAY, WEEKDAY, DayOfWeek.FRIDAY, WEEKDAY, DayOfWeek.SATURDAY,
			List.of(new Shift(LocalTime.of(7, 30), LocalTime.of(11, 30)))),
			Set.of(LocalDate.parse("2026-12-08"), LocalDate.parse("2026-12-23"))::contains);

	private static Instant at(String dateTime) {
		return LocalDateTime.parse(dateTime).atZone(COLOMBIA).toInstant();
	}

	private Instant after(String dateTime, int minutes) {
		return hours.after(at(dateTime), Duration.ofMinutes(minutes));
	}

	@Test
	void theLunchBreakDoesNotCount() {
		// El ejemplo de la especificación: lunes a las 11:20 a. m.
		assertThat(after("2026-12-14T11:20", 15)).isEqualTo(at("2026-12-14T13:35"));
		assertThat(after("2026-12-14T11:20", 60)).isEqualTo(at("2026-12-14T14:20"));
		assertThat(after("2026-12-14T11:20", 120)).isEqualTo(at("2026-12-14T15:20"));
	}

	@Test
	void insideAShiftItIsPlainTime() {
		assertThat(after("2026-12-14T08:00", 60)).isEqualTo(at("2026-12-14T09:00"));
		assertThat(after("2026-12-14T11:15", 15)).isEqualTo(at("2026-12-14T11:30"));
	}

	@Test
	void outsideTheHoursItStartsWhenTheNextShiftOpens() {
		assertThat(after("2026-12-14T12:00", 15)).isEqualTo(at("2026-12-14T13:45"));
		assertThat(after("2026-12-14T06:00", 15)).isEqualTo(at("2026-12-14T07:45"));
		// Viernes en la noche: sigue el sábado en la mañana
		assertThat(after("2026-12-18T18:00", 15)).isEqualTo(at("2026-12-19T07:45"));
		assertThat(after("2026-12-18T18:00", 120)).isEqualTo(at("2026-12-19T09:30"));
	}

	@Test
	void sundaysHolidaysAndClosedDaysAreSkipped() {
		// Sábado al final del turno: el domingo no cuenta
		assertThat(after("2026-12-19T11:20", 15)).isEqualTo(at("2026-12-21T07:35"));
		// Lunes 7 a última hora: el martes 8 es festivo
		assertThat(after("2026-12-07T16:50", 15)).isEqualTo(at("2026-12-09T07:35"));
		// Martes 22: el miércoles 23 la empresa cierra
		assertThat(after("2026-12-22T16:50", 15)).isEqualTo(at("2026-12-24T07:35"));
	}

	@Test
	void aLongDeadlineCrossesDays() {
		// Lunes 4:00 p. m.: queda 1 hora el lunes y la otra el martes
		assertThat(after("2026-12-14T16:00", 120)).isEqualTo(at("2026-12-15T08:30"));
	}

}
