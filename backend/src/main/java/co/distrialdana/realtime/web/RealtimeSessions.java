package co.distrialdana.realtime.web;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.handler.WebSocketHandlerDecoratorFactory;

import co.distrialdana.realtime.RealtimeAudience;

/**
 * Las conexiones abiertas, de qué sesión es cada una y hasta cuándo sirve su token. Cada {@link #SWEEP_EVERY} cierra las
 * que tienen el token vencido; la web lo renueva y se vuelve a conectar. Las de una sesión cerrada se cierran al
 * momento con {@link #SESSION_CLOSED}, y la web lleva a iniciar sesión (07-api/realtime.md).
 */
class RealtimeSessions implements WebSocketHandlerDecoratorFactory, RealtimeAudience {

	static final Duration SWEEP_EVERY = Duration.ofSeconds(30);

	static final CloseStatus TOKEN_EXPIRED = new CloseStatus(4001, "El token de acceso venció");

	static final CloseStatus SESSION_CLOSED = new CloseStatus(4003, "La sesión se cerró");

	static final CloseStatus ACCOUNT_DISABLED = new CloseStatus(4004, "La cuenta se suspendió o se desactivó");

	private static final Logger log = LoggerFactory.getLogger(RealtimeSessions.class);

	private final Map<String, WebSocketSession> open = new ConcurrentHashMap<>();

	private final Map<String, Instant> expiresAt = new ConcurrentHashMap<>();

	private final Map<String, UUID> authSessions = new ConcurrentHashMap<>();

	/** Los destinos de cada conexión, por el id de su suscripción. */
	private final Map<String, Map<String, String>> subscriptions = new ConcurrentHashMap<>();

	/** Cuántas suscripciones tiene cada destino. */
	private final Map<String, Integer> watchers = new ConcurrentHashMap<>();

	private final Clock clock;

	private final int maxSubscriptions;

	RealtimeSessions(Clock clock, int maxSubscriptions) {
		this.clock = clock;
		this.maxSubscriptions = maxSubscriptions;
	}

	@Override
	public WebSocketHandler decorate(WebSocketHandler handler) {
		return new WebSocketHandlerDecorator(handler) {

			@Override
			public void afterConnectionEstablished(WebSocketSession session) throws Exception {
				open.put(session.getId(), session);
				super.afterConnectionEstablished(session);
			}

			@Override
			public void afterConnectionClosed(WebSocketSession session, CloseStatus closeStatus) throws Exception {
				open.remove(session.getId());
				expiresAt.remove(session.getId());
				authSessions.remove(session.getId());
				Map<String, String> left = subscriptions.remove(session.getId());
				if (left != null) {
					left.values().forEach(RealtimeSessions.this::unwatch);
				}
				super.afterConnectionClosed(session, closeStatus);
			}

		};
	}

	/** Lo anota el {@code CONNECT} cuando el token es válido. */
	void authenticated(String sessionId, UUID authSessionId, Instant tokenExpiresAt) {
		expiresAt.put(sessionId, tokenExpiresAt);
		authSessions.put(sessionId, authSessionId);
	}

	/** Si a la conexión le cabe otra suscripción. Los mensajes de una conexión llegan de a uno. */
	boolean hasRoom(String sessionId) {
		return subscriptions.getOrDefault(sessionId, Map.of()).size() < maxSubscriptions;
	}

	void subscribed(String sessionId, String subscriptionId, String destination) {
		String before = subscriptions.computeIfAbsent(sessionId, id -> new ConcurrentHashMap<>())
			.put(subscriptionId, destination);
		watchers.merge(destination, 1, Integer::sum);
		if (before != null) {
			unwatch(before);
		}
	}

	void unsubscribed(String sessionId, String subscriptionId) {
		Map<String, String> own = subscriptions.get(sessionId);
		String destination = own == null || subscriptionId == null ? null : own.remove(subscriptionId);
		if (destination != null) {
			unwatch(destination);
		}
	}

	private void unwatch(String destination) {
		watchers.computeIfPresent(destination, (key, count) -> count == 1 ? null : count - 1);
	}

	@Override
	public boolean isWatched(String destination) {
		return watchers.containsKey(destination);
	}

	/**
	 * Cierra las conexiones de una sesión que se cerró, con {@link #ACCOUNT_DISABLED} si fue porque la cuenta se
	 * suspendió o se desactivó. Devuelve cuántas cerró.
	 */
	int closeSession(UUID authSessionId, boolean accountDisabled) {
		int closed = 0;
		for (Map.Entry<String, UUID> entry : authSessions.entrySet()) {
			if (entry.getValue().equals(authSessionId)) {
				expiresAt.remove(entry.getKey());
				authSessions.remove(entry.getKey());
				if (close(open.get(entry.getKey()), accountDisabled ? ACCOUNT_DISABLED : SESSION_CLOSED)) {
					closed++;
				}
			}
		}
		return closed;
	}

	/** Cierra las conexiones con el token vencido. Devuelve cuántas cerró. */
	int closeExpired() {
		Instant now = clock.instant();
		int closed = 0;
		for (Map.Entry<String, Instant> entry : expiresAt.entrySet()) {
			if (!entry.getValue().isAfter(now)) {
				expiresAt.remove(entry.getKey());
				authSessions.remove(entry.getKey());
				if (close(open.get(entry.getKey()), TOKEN_EXPIRED)) {
					closed++;
				}
			}
		}
		return closed;
	}

	private static boolean close(WebSocketSession session, CloseStatus status) {
		if (session == null || !session.isOpen()) {
			return false;
		}
		try {
			session.close(status);
			return true;
		}
		catch (IOException ex) {
			log.debug("No se pudo cerrar una conexión ({}): {}", status.getCode(), ex.getMessage());
			return false;
		}
	}

	int openCount() {
		return open.size();
	}

}
