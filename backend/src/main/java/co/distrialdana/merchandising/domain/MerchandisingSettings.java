package co.distrialdana.merchandising.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import co.distrialdana.merchandising.domain.SettingsRuleBroken.Rule;

/**
 * La configuración de mercadeo, igual para todos los mercaderistas.
 *
 * @param cycleReferenceMonday un lunes que es semana 1
 * @param workdays la jornada de cada día, de lunes a sábado
 */
public record MerchandisingSettings(LocalDate cycleReferenceMonday, HolidayPolicy holidayPolicy,
		List<Workday> workdays) {

	private static final List<Integer> MONDAY_TO_SATURDAY = List.of(1, 2, 3, 4, 5, 6);

	public MerchandisingSettings {
		if (cycleReferenceMonday.getDayOfWeek() != DayOfWeek.MONDAY) {
			throw new SettingsRuleBroken(Rule.NOT_A_MONDAY);
		}
		workdays = List.copyOf(workdays.stream().sorted(Comparator.comparingInt(Workday::dayOfWeek)).toList());
		if (!workdays.stream().map(Workday::dayOfWeek).toList().equals(MONDAY_TO_SATURDAY)) {
			throw new SettingsRuleBroken(Rule.WEEK_INCOMPLETE);
		}
	}

	public Workday workday(int dayOfWeek) {
		return workdays.get(dayOfWeek - 1);
	}

}
