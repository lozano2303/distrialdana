package co.distrialdana.merchandising.api;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;

import co.distrialdana.merchandising.domain.HolidayPolicy;
import co.distrialdana.merchandising.domain.MerchandisingSettings;
import co.distrialdana.merchandising.domain.Workday;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** La configuración en la API (contracts/08-merchandising.yaml, Settings): la misma al leer y al guardar. */
record SettingsBody(@NotNull(message = "Falta el lunes de referencia") LocalDate cycleReferenceMonday,
		@NotNull(message = "Falta la regla de festivos") @Pattern(regexp = "move|keep|cancel",
				message = "La regla es move, keep o cancel") String holidayPolicy,
		@NotNull(message = "Falta la jornada") @Size(min = 6, max = 6,
				message = "La jornada va de lunes a sábado") List<@NotNull @Valid WorkdayBody> workdays) {

	SettingsBody {
		// Con una copia que acepta nulls, para que los revise la validación y respondan 400
		workdays = workdays == null ? null : workdays.stream().toList();
	}

	record WorkdayBody(@NotNull @Min(1) @Max(6) Integer dayOfWeek, @NotNull @Pattern(regexp = TIME,
			message = "La hora va como 07:30") String startsAt, @NotNull @Pattern(regexp = TIME,
					message = "La hora va como 07:30") String endsAt,
			@NotNull @Min(1) @Max(1439) Integer targetVisitMinutes) {

		private static final String TIME = "([01][0-9]|2[0-3]):[0-5][0-9]";

		static WorkdayBody of(Workday day) {
			return new WorkdayBody(day.dayOfWeek(), day.startsAt().toString(), day.endsAt().toString(),
					day.targetVisitMinutes());
		}

	}

	static SettingsBody of(MerchandisingSettings settings) {
		return new SettingsBody(settings.cycleReferenceMonday(),
				settings.holidayPolicy().name().toLowerCase(Locale.ROOT),
				settings.workdays().stream().map(WorkdayBody::of).toList());
	}

	MerchandisingSettings toSettings() {
		return new MerchandisingSettings(cycleReferenceMonday,
				HolidayPolicy.valueOf(holidayPolicy.toUpperCase(Locale.ROOT)),
				workdays.stream()
					.map(day -> new Workday(day.dayOfWeek(), LocalTime.parse(day.startsAt()),
							LocalTime.parse(day.endsAt()), day.targetVisitMinutes()))
					.toList());
	}

}
