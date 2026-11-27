package co.distrialdana.notifications.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.JsonPath;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.notifications.Notifications;
import co.distrialdana.notifications.Notifications.Notice;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.service.AccessTokens;

/** HU-NOT-001 CA1, CA3 y CA4: la campana, leer y borrar, y que cada quien vea solo lo suyo. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
class MyNotificationsControllerTests {

	private static final String BASE = "/api/v1/notifications/me/notifications";

	@Autowired
	private MockMvcTester mvc;

	@Autowired
	private AccessTokens accessTokens;

	@Autowired
	private Notifications notifications;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	private UUID ana;

	private UUID beto;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		ana = UUID.randomUUID();
		beto = UUID.randomUUID();
	}

	private String token(UUID userId) {
		return "Bearer " + accessTokens.issue(userId, UUID.randomUUID(), List.of("customer"), clock.instant());
	}

	private boolean send(UUID recipient, UUID eventId, String when) {
		clock.advance(Duration.ofSeconds(1));
		return notifications.send(new Notice("password_changed", recipient, Map.of("changedAt", when),
				"/cuenta/seguridad", "security", recipient.toString(), eventId));
	}

	private MvcTestResult get(String path, UUID userId) {
		return mvc.get().uri(BASE + path).header(HttpHeaders.AUTHORIZATION, token(userId)).exchange();
	}

	private MvcTestResult post(String path, UUID userId) {
		return mvc.post().uri(BASE + path).header(HttpHeaders.AUTHORIZATION, token(userId)).exchange();
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Test
	void eachPersonSeesOnlyTheirOwnNoticesNewestFirst() {
		send(ana, UUID.randomUUID(), "1 de noviembre, 8:00 a. m.");
		send(ana, UUID.randomUUID(), "2 de noviembre, 8:00 a. m.");
		send(ana, UUID.randomUUID(), "3 de noviembre, 8:00 a. m.");
		send(beto, UUID.randomUUID(), "4 de noviembre, 8:00 a. m.");

		// CA1 y CA4: el aviso ya armado, y solo los propios
		MvcTestResult page = get("?limit=2", ana);
		assertThat(page).hasStatus(HttpStatus.OK)
			.bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(2))
			.hasPathSatisfying("$.items[0].type", value -> value.assertThat().isEqualTo("password_changed"))
			.hasPathSatisfying("$.items[0].title", value -> value.assertThat().isEqualTo("Tu contraseña cambió"))
			.hasPathSatisfying("$.items[0].body",
					value -> value.assertThat().asString().contains("el 3 de noviembre, 8:00 a. m."))
			.hasPathSatisfying("$.items[0].read", value -> value.assertThat().isEqualTo(false));
		String cursor = JsonPath.read(body(page), "$.nextCursor");
		assertThat(get("?after=" + cursor, ana)).bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(1))
			.hasPathSatisfying("$.items[0].body", value -> value.assertThat().asString().contains("1 de noviembre"))
			.hasPathSatisfying("$.nextCursor", value -> value.assertThat().isNull());

		// CA3: la campana y marcar como leído
		assertThat(get("/unread-count", ana)).bodyJson()
			.hasPathSatisfying("$.unread", value -> value.assertThat().isEqualTo(3));
		String first = JsonPath.read(body(page), "$.items[0].notificationId");
		assertThat(post("/" + first + "/read", ana)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(get("/unread-count", ana)).bodyJson()
			.hasPathSatisfying("$.unread", value -> value.assertThat().isEqualTo(2));
		assertThat(get("?unreadOnly=true", ana)).bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(2));

		// El aviso de otra persona no existe para mí
		assertThat(post("/" + first + "/read", beto)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.delete().uri(BASE + "/" + first).header(HttpHeaders.AUTHORIZATION, token(beto)).exchange())
			.hasStatus(HttpStatus.NOT_FOUND);

		assertThat(post("/read-all", ana)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(get("/unread-count", ana)).bodyJson()
			.hasPathSatisfying("$.unread", value -> value.assertThat().isEqualTo(0));
		assertThat(get("/unread-count", beto)).bodyJson()
			.hasPathSatisfying("$.unread", value -> value.assertThat().isEqualTo(1));
	}

	@Test
	void aDismissedNoticeDoesNotComeBack() {
		UUID event = UUID.randomUUID();
		assertThat(send(ana, event, "hoy")).isTrue();
		// El Outbox puede entregar el mismo evento dos veces: el aviso no se repite
		assertThat(send(ana, event, "hoy")).isFalse();
		String id = JsonPath.read(body(get("", ana)), "$.items[0].notificationId");

		assertThat(mvc.delete().uri(BASE + "/" + id).header(HttpHeaders.AUTHORIZATION, token(ana)).exchange())
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, event, "hoy")).isFalse();
		assertThat(get("", ana)).bodyJson()
			.hasPathSatisfying("$.items.length()", value -> value.assertThat().isEqualTo(0));

		send(ana, UUID.randomUUID(), "mañana");
		send(ana, UUID.randomUUID(), "pasado");
		assertThat(post("/dismiss-all", ana)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(get("/unread-count", ana)).bodyJson()
			.hasPathSatisfying("$.unread", value -> value.assertThat().isEqualTo(0));
		assertThat(jdbc.queryForObject(
				"select count(*) from notifications.notification where recipient_app_user_id = ? and dismissed_at is not null",
				Integer.class, ana)).isEqualTo(3);
	}

	@Test
	void unknownTypesAndBadRequestsAreHandled() {
		assertThat(notifications.send(new Notice("no_existe", ana, Map.of(), null, null, null, UUID.randomUUID())))
			.isFalse();
		assertThat(get("?limit=0", ana)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(get("?after=no-es-un-cursor", ana)).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.hasPathSatisfying("$.code", value -> value.assertThat().isEqualTo("invalid_cursor"));
		assertThat(mvc.get().uri(BASE).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
	}

}
