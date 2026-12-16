package co.distrialdana.quotes.domain;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * El horario laboral con que se cuentan los plazos de las cotizaciones (12-ux-ui/quote-deadlines.md#el-horario-laboral).
 * Un día puede tener varios turnos; los días cerrados (festivos y cierres de la empresa) no cuentan. Las horas son de
 * Colombia.
 *
 * @param week los turnos de cada día; un día sin turnos no se atiende
 * @param closed si un día no se atiende aunque tenga turnos
 */
public record WorkingHours(Map<DayOfWeek, List<Shift>> week, Predicate<LocalDate> closed) {

	public static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

	/** Hasta dónde se busca un turno abierto antes de rendirse: un horario sin turnos no tiene plazos. */
	private static final int MAX_DAYS = 366;

	public record Shift(LocalTime opens, LocalTime closes) {

		public Shift {
			if (!closes.isAfter(opens)) {
				throw new IllegalArgumentException("El turno cierra antes de abrir: " + opens + " a " + closes);
			}
		}

	}

	public WorkingHours {
		Map<DayOfWeek, List<Shift>> sorted = new EnumMap<>(DayOfWeek.class);
		week.forEach((day, shifts) -> sorted.put(day,
				shifts.stream().sorted(Comparator.comparing(Shift::opens)).toList()));
		week = Map.copyOf(sorted);
	}

	/**
	 * El momento en que se cumplen {@code work} de horario laboral contando desde {@code from}. Si {@code from} cae
	 * fuera del horario, se empieza a contar cuando abre el siguiente turno.
	 */
	public Instant after(Instant from, Duration work) {
		ZonedDateTime cursor = from.atZone(COLOMBIA);
		Duration left = work;
		for (int days = 0; days <= MAX_DAYS; days++) {
			LocalDate day = cursor.toLocalDate();
			if (!closed.test(day)) {
				for (Shift shift : week.getOrDefault(day.getDayOfWeek(), List.of())) {
					ZonedDateTime opens = day.atTime(shift.opens()).atZone(COLOMBIA);
					ZonedDateTime closes = day.atTime(shift.closes()).atZone(COLOMBIA);
					if (!cursor.isBefore(closes)) {
						continue;
					}
					ZonedDateTime start = cursor.isAfter(opens) ? cursor : opens;
					Duration available = Duration.between(start, closes);
					if (left.compareTo(available) <= 0) {
						return start.plus(left).toInstant();
					}
					left = left.minus(available);
					cursor = closes;
				}
			}
			cursor = day.plusDays(1).atStartOfDay(COLOMBIA);
		}
		throw new IllegalStateException("No hay horario laboral en el próximo año");
	}

}
