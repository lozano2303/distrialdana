package co.distrialdana.merchandising.domain;

import java.time.Duration;
import java.time.LocalTime;

import co.distrialdana.merchandising.domain.SettingsRuleBroken.Rule;

/**
 * La jornada de un día, de lunes (1) a sábado (6).
 *
 * @param targetVisitMinutes la meta de tiempo de visita
 */
public record Workday(int dayOfWeek, LocalTime startsAt, LocalTime endsAt, int targetVisitMinutes) {

	public Workday {
		if (dayOfWeek < 1 || dayOfWeek > 6) {
			throw new IllegalArgumentException("Día no válido: " + dayOfWeek);
		}
		if (!startsAt.isBefore(LocalTime.NOON)) {
			throw new SettingsRuleBroken(Rule.STARTS_TOO_LATE);
		}
		if (!endsAt.isAfter(startsAt)) {
			throw new SettingsRuleBroken(Rule.ENDS_BEFORE_START);
		}
		if (targetVisitMinutes < 1 || targetVisitMinutes > Duration.between(startsAt, endsAt).toMinutes()) {
			throw new SettingsRuleBroken(Rule.TARGET_DOES_NOT_FIT);
		}
	}

}
