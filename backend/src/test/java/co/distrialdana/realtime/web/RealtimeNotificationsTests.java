package co.distrialdana.realtime.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.lang.reflect.Type;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import co.distrialdana.MutableClock;
import co.distrialdana.TestcontainersConfiguration;
import co.distrialdana.realtime.RealtimeSignals;
import co.distrialdana.security.AccountLocked;
import co.distrialdana.security.SecurityTestSupport;
import co.distrialdana.security.TestSessions;
import co.distrialdana.security.persistence.AppUser;
import co.distrialdana.security.persistence.AppUserRepository;
import co.distrialdana.security.persistence.UserStatusRepository;
import co.distrialdana.security.persistence.UserType;
import co.distrialdana.security.service.AccessTokens;
import co.distrialdana.security.persistence.SessionRevokeReason;
import co.distrialdana.security.service.SessionService;

/** El aviso al instante (07-api/realtime.md): un cliente STOMP real contra el proceso de tiempo real. */
@Import({ TestcontainersConfiguration.class, SecurityTestSupport.ClockConfig.class })
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "spring.flyway.enabled=true")
@ActiveProfiles("realtime")
class RealtimeNotificationsTests {

	private static final Duration WAIT = Duration.ofSeconds(10);

	@LocalServerPort
	private int port;

	@Autowired
	private TestSessions testSessions;

	@Autowired
	private SessionService sessionService;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private UserStatusRepository statuses;

	@Autowired
	private ApplicationEventPublisher events;

	@Autowired
	private RealtimeSignals signals;

	@Autowired
	private RealtimeSessions sessions;

	@Autowired
	private TransactionTemplate tx;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private MutableClock clock;

	private WebSocketStompClient client;

	@BeforeEach
	void setUp() {
		clock.set(Instant.now());
		client = new WebSocketStompClient(new StandardWebSocketClient());
		client.setMessageConverter(new JacksonJsonMessageConverter());
		await().atMost(WAIT)
			.until(() -> jdbc.queryForObject(
					"select count(*) from pg_stat_activity where query ilike 'LISTEN " + RealtimeSignals.CHANNEL + "%'",
					Integer.class) > 0);
	}

	@AfterEach
	void tearDown() {
		client.stop();
	}

	private UUID user() {
		return tx.execute(t -> users.save(new AppUser(statuses.findByCode("active").orElseThrow(), UserType.INTERNAL,
				"tiempo-real-" + UUID.randomUUID() + "@example.com"))
			.getId());
	}

	private StompSession connect(String token) throws Exception {
		StompHeaders connect = new StompHeaders();
		if (token != null) {
			connect.add("Authorization", "Bearer " + token);
		}
		return client
			.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(), connect,
					new StompSessionHandlerAdapter() {
					})
			.get(5, TimeUnit.SECONDS);
	}

	private StompSession connectAs(UUID userId) throws Exception {
		return connect(testSessions.issue(userId, List.of("billing"), Instant.now()));
	}

	@SuppressWarnings("unchecked")
	private static BlockingQueue<Map<String, Object>> subscribe(StompSession session, String destination) {
		BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();
		session.subscribe(destination, new StompFrameHandler() {

			@Override
			public Type getPayloadType(StompHeaders headers) {
				return Map.class;
			}

			@Override
			public void handleFrame(StompHeaders headers, Object payload) {
				received.add((Map<String, Object>) payload);
			}

		});
		return received;
	}

	/** Espera a que el servidor tenga la suscripción: un recibo de STOMP no llega con el intermediario simple. */
	private static void settle() throws InterruptedException {
		Thread.sleep(300);
	}

	@Test
	@SuppressWarnings("unchecked")
	void aNewNoticeArrivesAtOnceWithTheBellCount() throws Exception {
		UUID laura = user();
		UUID pedro = user();
		BlockingQueue<Map<String, Object>> lauras = subscribe(connectAs(laura), "/user/queue/notifications");
		BlockingQueue<Map<String, Object>> pedros = subscribe(connectAs(pedro), "/user/queue/notifications");
		settle();

		tx.executeWithoutResult(t -> events.publishEvent(AccountLocked.of(laura, Instant.parse("2026-11-27T20:45:00Z"))));

		Map<String, Object> message = lauras.poll(WAIT.toSeconds(), TimeUnit.SECONDS);
		assertThat(message).isNotNull().containsEntry("type", "notification_created").containsKey("occurredAt");
		Map<String, Object> data = (Map<String, Object>) message.get("data");
		assertThat(data).containsEntry("unreadCount", 1);
		assertThat((Map<String, Object>) data.get("notification")).containsEntry("type", "account_locked")
			.containsEntry("title", "Tu cuenta se bloqueó")
			.containsEntry("read", false);
		// A los demás no les llega
		assertThat(pedros.poll(1, TimeUnit.SECONDS)).isNull();
	}

	@Test
	void nothingLeavesWhenTheTransactionRollsBack() throws Exception {
		UUID ana = user();
		BlockingQueue<Map<String, Object>> received = subscribe(connectAs(ana), "/user/queue/notifications");
		settle();

		tx.executeWithoutResult(t -> {
			jdbc.update("""
					insert into notifications.notification (notification_type_id, recipient_app_user_id, title, body)
					select notification_type_id, ?, 'De prueba', 'De prueba' from notifications.notification_type
					where code = 'account_locked'
					""", ana);
			signals.notify("notification_created", Map.of("userId", ana.toString(), "notificationId",
					UUID.randomUUID().toString()));
			t.setRollbackOnly();
		});

		assertThat(received.poll(2, TimeUnit.SECONDS)).isNull();
	}

	@Test
	void withoutAValidTokenTheConnectionIsRefused() {
		assertThatThrownBy(() -> connect(null)).isInstanceOf(Exception.class);
		assertThatThrownBy(() -> connect("no.es.un-token")).isInstanceOf(Exception.class);
	}

	@Test
	@SuppressWarnings("unchecked")
	void topicsThatDoNotExistYetAreDenied() throws Exception {
		StompSession session = connectAs(user());
		BlockingQueue<Map<String, Object>> errors = subscribe(session, "/user/queue/errors");
		settle();

		subscribe(session, "/topic/quotes/" + UUID.randomUUID());

		Map<String, Object> error = errors.poll(WAIT.toSeconds(), TimeUnit.SECONDS);
		assertThat(error).isNotNull().containsEntry("type", "subscription_denied");
		assertThat((String) ((Map<String, Object>) error.get("data")).get("destination")).startsWith("/topic/quotes/");
		assertThat(session.isConnected()).isTrue();
	}

	@Test
	void anExpiredTokenClosesTheConnection() throws Exception {
		StompSession session = connectAs(user());
		settle();

		clock.advance(AccessTokens.VALIDITY.plusMinutes(1));
		assertThat(sessions.closeExpired()).isPositive();

		await().atMost(WAIT).untilAsserted(() -> assertThat(session.isConnected()).isFalse());
	}

	@Test
	void whenTheSessionClosesItsConnectionClosesWith4003() throws Exception {
		UUID ana = user();
		String token = testSessions.issue(ana, List.of("billing"), Instant.now());
		UUID jti = jdbc.queryForObject("select jti from security.auth_session where app_user_id = ?", UUID.class, ana);
		BlockingQueue<CloseStatus> closed = connectRaw(token);

		tx.executeWithoutResult(t -> sessionService.revokeMine(ana, jti));

		CloseStatus status = closed.poll(WAIT.toSeconds(), TimeUnit.SECONDS);
		assertThat(status).isNotNull();
		assertThat(status.getCode()).isEqualTo(4003);
		// Con el token de esa sesión ya no se vuelve a conectar
		assertThatThrownBy(() -> connect(token)).isInstanceOf(Exception.class);
	}

	@Test
	void whenTheAccountIsSuspendedItsConnectionClosesWith4004() throws Exception {
		UUID ana = user();
		String token = testSessions.issue(ana, List.of("customer"), Instant.now());
		BlockingQueue<CloseStatus> closed = connectRaw(token);

		tx.executeWithoutResult(
				t -> sessionService.revokeAll(users.findById(ana).orElseThrow(), SessionRevokeReason.ADMIN_ACTION));

		CloseStatus status = closed.poll(WAIT.toSeconds(), TimeUnit.SECONDS);
		assertThat(status).isNotNull();
		assertThat(status.getCode()).isEqualTo(4004);
	}

	/** Se conecta sin cliente STOMP, para ver el código con el que el servidor cierra la conexión. */
	private BlockingQueue<CloseStatus> connectRaw(String token) throws Exception {
		BlockingQueue<String> frames = new LinkedBlockingQueue<>();
		BlockingQueue<CloseStatus> closed = new LinkedBlockingQueue<>();
		WebSocketSession raw = new StandardWebSocketClient().execute(new TextWebSocketHandler() {

			@Override
			protected void handleTextMessage(WebSocketSession session, TextMessage message) {
				frames.add(message.getPayload());
			}

			@Override
			public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
				closed.add(status);
			}

		}, "ws://localhost:" + port + "/ws").get(5, TimeUnit.SECONDS);
		raw.sendMessage(new TextMessage("CONNECT\naccept-version:1.2\nhost:localhost\nAuthorization:Bearer " + token
				+ "\n\n\u0000"));
		assertThat(frames.poll(WAIT.toSeconds(), TimeUnit.SECONDS)).startsWith("CONNECTED");
		return closed;
	}

}
