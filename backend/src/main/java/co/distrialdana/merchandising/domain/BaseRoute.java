package co.distrialdana.merchandising.domain;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import co.distrialdana.merchandising.domain.RouteRuleBroken.Rule;

/**
 * La ruta base de un mercaderista: lo que hace cada día de la semana 1 y de la semana 2, que se repiten sin parar
 * (HU-MER-001). Los bloques quedan por semana, día y puesto.
 */
public record BaseRoute(List<RouteItem> items) {

	/**
	 * Con la entrada antes del mediodía ({@link Workday}), un día de 12 horas siempre termina antes de la medianoche, aunque
	 * después cambie la jornada.
	 */
	public static final int MAX_DAY_MINUTES = 12 * 60;

	public static final BaseRoute EMPTY = new BaseRoute(List.of());

	/** Un día del ciclo: la semana 1 o 2, y de lunes (1) a sábado (6). */
	public record Slot(int cycleWeek, int dayOfWeek) implements Comparable<Slot> {

		private static final Comparator<Slot> ORDER = Comparator.comparingInt(Slot::cycleWeek)
			.thenComparingInt(Slot::dayOfWeek);

		public Slot {
			if (cycleWeek < 1 || cycleWeek > 2 || dayOfWeek < 1 || dayOfWeek > 6) {
				throw new IllegalArgumentException("Día del ciclo no válido: " + cycleWeek + "/" + dayOfWeek);
			}
		}

		@Override
		public int compareTo(Slot other) {
			return ORDER.compare(this, other);
		}

	}

	public BaseRoute {
		items = List.copyOf(items.stream()
			.sorted(Comparator.comparing(RouteItem::slot).thenComparingInt(RouteItem::position))
			.toList());
		bySlot(items).values().forEach(BaseRoute::check);
	}

	private static void check(List<RouteItem> day) {
		for (int i = 0; i < day.size(); i++) {
			if (day.get(i).position() != i + 1) {
				throw new RouteRuleBroken(Rule.POSITIONS);
			}
		}
		if (day.stream().filter(item -> item.type() == RouteItemType.LUNCH).count() > 1) {
			throw new RouteRuleBroken(Rule.TWO_LUNCHES);
		}
		if (day.stream().mapToInt(RouteItem::durationMinutes).sum() > MAX_DAY_MINUTES) {
			throw new RouteRuleBroken(Rule.DAY_TOO_LONG);
		}
	}

	private static Map<Slot, List<RouteItem>> bySlot(List<RouteItem> items) {
		return items.stream().collect(Collectors.groupingBy(RouteItem::slot, TreeMap::new, Collectors.toList()));
	}

	/** Solo los días con bloques, en orden. */
	public Map<Slot, List<RouteItem>> days() {
		return bySlot(items);
	}

	public int visitsIn(int cycleWeek) {
		return (int) items.stream()
			.filter(item -> item.type() == RouteItemType.VISIT && item.slot().cycleWeek() == cycleWeek)
			.count();
	}

	public Set<UUID> customers() {
		return items.stream().map(RouteItem::customerId).filter(Objects::nonNull).collect(Collectors.toUnmodifiableSet());
	}

}
