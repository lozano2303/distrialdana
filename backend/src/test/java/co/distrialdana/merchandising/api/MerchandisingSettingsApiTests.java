package co.distrialdana.merchandising.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import tools.jackson.databind.JsonNode;

/** La configuración de mercadeo (12-ux-ui/marketing-routes.md#m5-la-configuración). */
class MerchandisingSettingsApiTests extends MerchandisingTestSupport {

	private static String settings(String monday, String policy, String starts, String ends, int days) {
		return """
				{"cycleReferenceMonday": "%s", "holidayPolicy": "%s", "workdays": [%s]}""".formatted(monday, policy,
				IntStream.rangeClosed(1, days)
					.mapToObj(day -> """
							{"dayOfWeek": %d, "startsAt": "%s", "endsAt": "%s", "targetVisitMinutes": 300}"""
						.formatted(day, starts, ends))
					.collect(Collectors.joining(", ")));
	}

	/** La configuración es de todos: se deja como estaba para las demás pruebas. */
	@AfterEach
	void restore() {
		jdbc.update("update merchandising.merchandising_setting set cycle_reference_monday = '2026-01-05', holiday_policy = 'move'");
		jdbc.update("update merchandising.workday set starts_at = '07:30', ends_at = '16:30', target_visit_minutes = 420");
	}

	private MvcTestResult save(String body) {
		return put(admin, "/settings", tagOf(get(admin, "/settings")), body);
	}

	@Test
	void itStartsWithTheSuggestedValues() {
		JsonNode settings = read(get(coordinator, "/settings"));

		assertThat(settings.get("cycleReferenceMonday").asString()).isEqualTo("2026-01-05");
		assertThat(settings.get("holidayPolicy").asString()).isEqualTo("move");
		assertThat(settings.get("workdays")).hasSize(6);
		assertThat(settings.get("workdays").get(5).get("endsAt").asString()).isEqualTo("16:30");
	}

	@Test
	void theAdminChangesItAndItIsAudited() {
		String seen = tagOf(get(admin, "/settings"));
		MvcTestResult saved = put(admin, "/settings", seen, settings("2026-01-12", "cancel", "08:00", "15:00", 6));

		JsonNode body = read(saved);
		assertThat(body.get("holidayPolicy").asString()).isEqualTo("cancel");
		assertThat(body.get("workdays").get(0).get("startsAt").asString()).isEqualTo("08:00");
		assertThat(read(get(coordinator, "/settings"))).isEqualTo(body);
		assertThat(jdbc.queryForObject("""
				select old_values::text || new_values::text from security.audit_log
				where module = 'merchandising' and action = 'settings.update' order by audit_log_id desc limit 1""",
				String.class)).contains("2026-01-05", "2026-01-12");

		// El que no había visto el cambio no lo pisa
		assertProblem(put(admin, "/settings", seen, settings("2026-01-05", "move", "07:30", "16:30", 6)),
				HttpStatus.PRECONDITION_FAILED, "precondition_failed");
		assertProblem(put(admin, "/settings", null, settings("2026-01-05", "move", "07:30", "16:30", 6)),
				HttpStatus.PRECONDITION_REQUIRED, "precondition_required");
	}

	@Test
	void savingTheSameChangesNothing() {
		MvcTestResult before = get(admin, "/settings");
		MvcTestResult saved = put(admin, "/settings", tagOf(before), read(before).toString());

		assertThat(saved).hasStatusOk();
		assertThat(tagOf(saved)).isEqualTo(tagOf(before));
	}

	@Test
	void aWrongConfigurationIsRejected() {
		assertProblem(save(settings("2026-01-06", "move", "07:30", "16:30", 6)), HttpStatus.UNPROCESSABLE_CONTENT,
				"invalid_settings");
		assertProblem(save(settings("2026-01-05", "move", "12:00", "18:00", 6)), HttpStatus.UNPROCESSABLE_CONTENT,
				"invalid_settings");
		assertProblem(save(settings("2026-01-05", "move", "10:00", "09:00", 6)), HttpStatus.UNPROCESSABLE_CONTENT,
				"invalid_settings");
		assertProblem(save(settings("2026-01-05", "move", "10:00", "11:00", 6)), HttpStatus.UNPROCESSABLE_CONTENT,
				"invalid_settings");
		assertThat(save(settings("2026-01-05", "move", "07:30", "16:30", 5))).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(save(settings("2026-01-05", "skip", "07:30", "16:30", 6))).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(save(settings("2026-01-05", "move", "25:00", "16:30", 6))).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void onlyTheAdminChangesIt() {
		String body = settings("2026-01-05", "move", "07:30", "16:30", 6);
		assertThat(put(coordinator, "/settings", "\"0\"", body)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(token("sales_advisor"), "/settings")).hasStatus(HttpStatus.FORBIDDEN);
	}

}
