package co.distrialdana.realtime.service;

import java.util.Map;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import co.distrialdana.realtime.RealtimeSignals;
import co.distrialdana.security.SessionRevoked;

/**
 * Cuando se cierra una sesión, avisa al proceso de tiempo real para que cierre su conexión con el código 4003, o 4004 si
 * fue porque la cuenta se suspendió o se desactivó (ADR-006).
 * Corre dentro de la transacción del cierre: si se deshace, el aviso no sale.
 */
@Component
class SessionClosings {

	static final String TYPE = "session_revoked";

	private final RealtimeSignals signals;

	SessionClosings(RealtimeSignals signals) {
		this.signals = signals;
	}

	@EventListener
	void on(SessionRevoked event) {
		signals.notify(TYPE, Map.of("sessionId", event.sessionId().toString(), "accountDisabled",
				String.valueOf(event.accountDisabled())));
	}

}
