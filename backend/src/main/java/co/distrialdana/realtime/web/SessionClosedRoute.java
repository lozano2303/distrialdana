package co.distrialdana.realtime.web;

import java.util.Map;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import co.distrialdana.realtime.RealtimeMessenger;
import co.distrialdana.realtime.RealtimeRoute;
import co.distrialdana.security.AccessTokenVerifier;

/**
 * Una sesión se cerró: este proceso la olvida y cierra su conexión con el código 4003, o 4004 si la cuenta se suspendió
 * o se desactivó (07-api/realtime.md).
 */
@Component
@Profile("realtime")
class SessionClosedRoute implements RealtimeRoute {

	private final RealtimeSessions sessions;

	private final AccessTokenVerifier verifier;

	SessionClosedRoute(RealtimeSessions sessions, AccessTokenVerifier verifier) {
		this.sessions = sessions;
		this.verifier = verifier;
	}

	@Override
	public String type() {
		return "session_revoked";
	}

	@Override
	public void deliver(Map<String, String> ids, RealtimeMessenger messenger) {
		UUID sessionId = UUID.fromString(ids.get("sessionId"));
		verifier.sessionClosed(sessionId);
		sessions.closeSession(sessionId, Boolean.parseBoolean(ids.get("accountDisabled")));
	}

}
