package co.distrialdana.merchandising.api;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import co.distrialdana.merchandising.domain.BaseRoute;
import co.distrialdana.merchandising.domain.BaseRoute.Slot;
import co.distrialdana.merchandising.domain.RouteItem;
import co.distrialdana.merchandising.domain.RouteItemType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** La ruta completa, con sus dos semanas (contracts/08-merchandising.yaml, RouteItemInput). */
record SaveRouteRequest(@NotNull(message = "Faltan los bloques") @Size(max = 360,
		message = "Son hasta 30 bloques por día") List<@NotNull(message = "Hay un bloque vacío") @Valid Item> items) {

	SaveRouteRequest {
		// Con una copia que acepta nulls, para que los revise la validación y respondan 400
		items = items == null ? null : items.stream().toList();
	}

	record Item(@NotNull @Min(1) @Max(2) Integer cycleWeek, @NotNull @Min(1) @Max(6) Integer dayOfWeek,
			@NotNull @Min(1) @Max(RouteItem.MAX_POSITION) Integer position,
			@NotNull @Pattern(regexp = "visit|task|lunch|break",
					message = "El bloque es visit, task, lunch o break") String type,
			@NotNull @Min(RouteItem.MIN_MINUTES) @Max(RouteItem.MAX_MINUTES) Integer durationMinutes, UUID customerId,
			String taskText) {

		Item {
			taskText = taskText == null ? null : taskText.strip();
		}

		@AssertTrue(message = "La duración va de 10 en 10 minutos")
		boolean isDurationInSteps() {
			return durationMinutes == null || durationMinutes % RouteItem.STEP_MINUTES == 0;
		}

		@AssertTrue(message = "El cliente va en las visitas, y solo en ellas")
		boolean isCustomerOnlyInVisits() {
			return "visit".equals(type) == (customerId != null);
		}

		@AssertTrue(message = "El texto va en las tareas, y solo en ellas, con 1 a 100 caracteres")
		boolean isTextOnlyInTasks() {
			if (!"task".equals(type)) {
				return taskText == null;
			}
			return taskText != null && !taskText.isEmpty() && taskText.length() <= RouteItem.MAX_TASK_LENGTH
					&& taskText.chars().noneMatch(Character::isISOControl);
		}

		RouteItem toItem() {
			return new RouteItem(new Slot(cycleWeek, dayOfWeek), position,
					RouteItemType.valueOf(type.toUpperCase(Locale.ROOT)), durationMinutes, customerId, taskText);
		}

	}

	BaseRoute toRoute() {
		return new BaseRoute(items.stream().map(Item::toItem).toList());
	}

}
