package co.distrialdana.merchandising.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import co.distrialdana.merchandising.domain.SettingsRuleBroken.Rule;

/** Lo que la configuración acepta (12-ux-ui/marketing-routes.md#m5-la-configuración). */
class MerchandisingSettingsTests {

	private static final LocalDate MONDAY = LocalDate.of(2026, 1, 5);

	private static List<Workday> week() {
		return new ArrayList<>(IntStream.rangeClosed(1, 6)
			.mapToObj(day -> new Workday(day, LocalTime.of(7, 30), LocalTime.of(16, 30), 420))
			.toList());
	}

	private static Rule broken(LocalDate reference, List<Workday> week) {
		try {
			new MerchandisingSettings(reference, HolidayPolicy.MOVE, week);
		}
		catch (SettingsRuleBroken ex) {
			return ex.rule();
		}
		return null;
	}

	private static Rule withMonday(String starts, String ends, int target) {
		try {
			List<Workday> week = week();
			week.set(0, new Workday(1, LocalTime.parse(starts), LocalTime.parse(ends), target));
			return broken(MONDAY, week);
		}
		catch (SettingsRuleBroken ex) {
			return ex.rule();
		}
	}

	@Test
	void theReferenceDayIsAMonday() {
		assertThat(broken(MONDAY, week())).isNull();
		assertThat(broken(MONDAY.plusDays(1), week())).isEqualTo(Rule.NOT_A_MONDAY);
	}

	@Test
	void eachDayFromMondayToSaturdayComesOnce() {
		assertThat(broken(MONDAY, week().subList(0, 5))).isEqualTo(Rule.WEEK_INCOMPLETE);
		List<Workday> repeated = week();
		repeated.set(5, repeated.getFirst());
		assertThat(broken(MONDAY, repeated)).isEqualTo(Rule.WEEK_INCOMPLETE);
	}

	@Test
	void theDaysAreKeptInOrder() {
		List<Workday> reversed = week().reversed();
		assertThat(new MerchandisingSettings(MONDAY, HolidayPolicy.MOVE, reversed).workdays())
			.extracting(Workday::dayOfWeek)
			.containsExactly(1, 2, 3, 4, 5, 6);
	}

	@Test
	void theWorkdayStartsInTheMorningEndsLaterAndFitsItsTarget() {
		assertThat(withMonday("11:59", "18:00", 300)).isNull();
		assertThat(withMonday("12:00", "18:00", 300)).isEqualTo(Rule.STARTS_TOO_LATE);
		assertThat(withMonday("08:00", "08:00", 10)).isEqualTo(Rule.ENDS_BEFORE_START);
		assertThat(withMonday("08:00", "12:00", 240)).isNull();
		assertThat(withMonday("08:00", "12:00", 241)).isEqualTo(Rule.TARGET_DOES_NOT_FIT);
		assertThat(withMonday("08:00", "12:00", 0)).isEqualTo(Rule.TARGET_DOES_NOT_FIT);
	}

}
