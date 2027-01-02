package co.distrialdana.merchandising.domain;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Un día de la ruta con sus horas: el primer bloque empieza con la jornada y cada uno sigue al anterior.
 *
 * @param visitMinutes el tiempo de las visitas y las tareas
 */
public record RouteDay(List<TimedItem> items, int visitMinutes, LocalTime endsAt, List<RouteWarning> warnings) {

	public record TimedItem(RouteItem item, LocalTime startsAt, LocalTime endsAt) {
	}

	public RouteDay {
		items = List.copyOf(items);
		warnings = List.copyOf(warnings);
	}

	/**
	 * @param day los bloques del día, en orden; al menos uno
	 * @param unavailable los clientes que ya no se pueden visitar
	 */
	public static RouteDay of(List<RouteItem> day, Workday workday, Set<UUID> unavailable) {
		List<TimedItem> timed = new ArrayList<>();
		LocalTime time = workday.startsAt();
		int visitMinutes = 0;
		for (RouteItem item : day) {
			LocalTime ends = time.plusMinutes(item.durationMinutes());
			timed.add(new TimedItem(item, time, ends));
			time = ends;
			visitMinutes += item.type().isVisitTime() ? item.durationMinutes() : 0;
		}
		return new RouteDay(timed, visitMinutes, time, warnings(day, workday, visitMinutes, time, unavailable));
	}

	private static List<RouteWarning> warnings(List<RouteItem> day, Workday workday, int visitMinutes, LocalTime endsAt,
			Set<UUID> unavailable) {
		List<RouteWarning> warnings = new ArrayList<>();
		if (endsAt.isAfter(workday.endsAt())) {
			warnings.add(RouteWarning.minutes(RouteWarning.Code.OVER_WORKDAY,
					(int) Duration.between(workday.endsAt(), endsAt).toMinutes()));
		}
		int difference = visitMinutes - workday.targetVisitMinutes();
		if (difference > 0) {
			warnings.add(RouteWarning.minutes(RouteWarning.Code.OVER_TARGET, difference));
		}
		else if (difference < 0) {
			warnings.add(RouteWarning.minutes(RouteWarning.Code.UNDER_TARGET, -difference));
		}
		if (day.stream().noneMatch(item -> item.type() == RouteItemType.LUNCH)) {
			warnings.add(new RouteWarning(RouteWarning.Code.NO_LUNCH, null, null));
		}
		long inactive = day.stream()
			.map(RouteItem::customerId)
			.filter(customer -> customer != null && unavailable.contains(customer))
			.distinct()
			.count();
		if (inactive > 0) {
			warnings.add(RouteWarning.count(RouteWarning.Code.INACTIVE_CUSTOMERS, (int) inactive));
		}
		return warnings;
	}

}
