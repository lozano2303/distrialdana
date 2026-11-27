package co.distrialdana.realtime.web;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.handler.WebSocketHandlerDecoratorFactory;

/**
 * Las conexiones abiertas y hasta cuándo sirve el token de cada una. Cada {@link #SWEEP_EVERY} cierra las que tienen el
 * token vencido; la web lo renueva y se vuelve a conectar (07-api/realtime.md).
 */
class RealtimeSessions implements WebSocketHandlerDecoratorFactory {

	static final Duration SWEEP_EVERY = Duration.ofSeconds(30);

	static final CloseStatus TOKEN_EXPIRED = new CloseStatus(4001, "El token de acceso venció");

	private static final Logger log = LoggerFactory.getLogger(RealtimeSessions.class);

	private final Map<String, WebSocketSession> open = new ConcurrentHashMap<>();

	private final Map<String, Instant> expiresAt = new ConcurrentHashMap<>();

	private final Clock clock;

	RealtimeSessions(Clock clock) {
		this.clock = clock;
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
				super.afterConnectionClosed(session, closeStatus);
			}

		};
	}

	/** Lo anota el {@code CONNECT} cuando el token es válido. */
	void authenticated(String sessionId, Instant tokenExpiresAt) {
		expiresAt.put(sessionId, tokenExpiresAt);
	}

	/** Cierra las conexiones con el token vencido. Devuelve cuántas cerró. */
	int closeExpired() {
		Instant now = clock.instant();
		int closed = 0;
		for (Map.Entry<String, Instant> entry : expiresAt.entrySet()) {
			if (!entry.getValue().isAfter(now)) {
				WebSocketSession session = open.get(entry.getKey());
				expiresAt.remove(entry.getKey());
				if (session != null && session.isOpen()) {
					try {
						session.close(TOKEN_EXPIRED);
						closed++;
					}
					catch (IOException ex) {
						log.debug("No se pudo cerrar una conexión vencida: {}", ex.getMessage());
					}
				}
			}
		}
		return closed;
	}

	int openCount() {
		return open.size();
	}

}
