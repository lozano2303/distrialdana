package co.distrialdana.merchandising.api;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

import co.distrialdana.merchandising.api.SettingsBody.WorkdayBody;
import co.distrialdana.merchandising.application.BaseRoutes.RouteView;
import co.distrialdana.merchandising.application.RouteCustomers.RouteCustomer;
import co.distrialdana.merchandising.domain.BaseRoute.Slot;
import co.distrialdana.merchandising.domain.RouteDay;
import co.distrialdana.merchandising.domain.RouteDay.TimedItem;
import co.distrialdana.merchandising.domain.RouteItem;
import co.distrialdana.merchandising.domain.RouteWarning;

/** La ruta base en la API (contracts/08-merchandising.yaml, BaseRoute). */
record RouteBody(UUID userId, String name, Integer agencyId, Instant updatedAt, String updatedByName,
		List<WorkdayBody> workdays, List<ItemBody> items, List<DayBody> days) {

	RouteBody {
		workdays = List.copyOf(workdays);
		items = List.copyOf(items);
		days = List.copyOf(days);
	}

	record CustomerBody(UUID customerId, String businessName, String address, String municipalityName, String zone,
			String salesChannel, String status) {

		static CustomerBody of(RouteCustomer customer) {
			return new CustomerBody(customer.customerId(), customer.businessName(), customer.address(),
					customer.municipalityName(), customer.zone(), customer.salesChannel(), code(customer.status()));
		}

	}

	/** {@code customer} solo sale en las visitas y {@code taskText} solo en las tareas. */
	record ItemBody(int cycleWeek, int dayOfWeek, int position, String type, int durationMinutes, String startsAt,
			String endsAt, @JsonInclude(Include.NON_NULL) CustomerBody customer,
			@JsonInclude(Include.NON_NULL) String taskText) {

		static ItemBody of(TimedItem timed, Map<UUID, RouteCustomer> customers) {
			RouteItem item = timed.item();
			return new ItemBody(item.slot().cycleWeek(), item.slot().dayOfWeek(), item.position(), code(item.type()),
					item.durationMinutes(), timed.startsAt().toString(), timed.endsAt().toString(),
					item.customerId() == null ? null : CustomerBody.of(customers.get(item.customerId())),
					item.taskText());
		}

	}

	record WarningBody(String code, @JsonInclude(Include.NON_NULL) Integer minutes,
			@JsonInclude(Include.NON_NULL) Integer count) {

		static WarningBody of(RouteWarning warning) {
			return new WarningBody(RouteBody.code(warning.code()), warning.minutes(), warning.count());
		}

	}

	record DayBody(int cycleWeek, int dayOfWeek, int visitMinutes, String endsAt, List<WarningBody> warnings) {

		DayBody {
			warnings = List.copyOf(warnings);
		}

		static DayBody of(Slot slot, RouteDay day) {
			return new DayBody(slot.cycleWeek(), slot.dayOfWeek(), day.visitMinutes(), day.endsAt().toString(),
					day.warnings().stream().map(WarningBody::of).toList());
		}

	}

	static RouteBody of(RouteView view) {
		return new RouteBody(view.merchandiser().userId(), view.merchandiser().name(), view.merchandiser().agencyId(),
				view.updatedAt(), view.updatedByName(), view.workdays().stream().map(WorkdayBody::of).toList(),
				view.days()
					.values()
					.stream()
					.flatMap(day -> day.items().stream())
					.map(item -> ItemBody.of(item, view.customers()))
					.toList(),
				view.days().entrySet().stream().map(day -> DayBody.of(day.getKey(), day.getValue())).toList());
	}

	/** Los códigos del contrato van en minúsculas. */
	static String code(Enum<?> value) {
		return value.name().toLowerCase(Locale.ROOT);
	}

}
