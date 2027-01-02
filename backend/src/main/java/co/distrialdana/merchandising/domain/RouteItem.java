package co.distrialdana.merchandising.domain;

import java.util.UUID;

import co.distrialdana.merchandising.domain.BaseRoute.Slot;

/**
 * Un bloque de la ruta base. La hora no se guarda: sale de la jornada y de los bloques anteriores ({@link RouteDay}).
 *
 * @param position su puesto en el día, desde 1
 * @param customerId solo en las visitas
 * @param taskText solo en las tareas
 */
public record RouteItem(Slot slot, int position, RouteItemType type, int durationMinutes, UUID customerId,
		String taskText) {

	public static final int MAX_POSITION = 30;

	public static final int MIN_MINUTES = 10;

	public static final int MAX_MINUTES = 300;

	/** Las duraciones van de 10 en 10. */
	public static final int STEP_MINUTES = 10;

	public static final int MAX_TASK_LENGTH = 100;

	public RouteItem {
		if (position < 1 || position > MAX_POSITION) {
			throw new IllegalArgumentException("Puesto fuera de rango: " + position);
		}
		if (durationMinutes < MIN_MINUTES || durationMinutes > MAX_MINUTES || durationMinutes % STEP_MINUTES != 0) {
			throw new IllegalArgumentException("Duración no válida: " + durationMinutes);
		}
		if ((type == RouteItemType.VISIT) != (customerId != null)) {
			throw new IllegalArgumentException("El cliente va solo en las visitas");
		}
		if ((type == RouteItemType.TASK) != (taskText != null)) {
			throw new IllegalArgumentException("El texto va solo en las tareas");
		}
		if (taskText != null && (taskText.isBlank() || taskText.length() > MAX_TASK_LENGTH)) {
			throw new IllegalArgumentException("El texto de la tarea tiene de 1 a 100 caracteres");
		}
	}

	public static RouteItem visit(Slot slot, int position, int minutes, UUID customerId) {
		return new RouteItem(slot, position, RouteItemType.VISIT, minutes, customerId, null);
	}

	public static RouteItem task(Slot slot, int position, int minutes, String text) {
		return new RouteItem(slot, position, RouteItemType.TASK, minutes, null, text);
	}

	public static RouteItem lunch(Slot slot, int position, int minutes) {
		return new RouteItem(slot, position, RouteItemType.LUNCH, minutes, null, null);
	}

	public static RouteItem pause(Slot slot, int position, int minutes) {
		return new RouteItem(slot, position, RouteItemType.BREAK, minutes, null, null);
	}

}
