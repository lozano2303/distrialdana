package co.distrialdana.security.service;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import co.distrialdana.security.persistence.AuthSession;
import co.distrialdana.security.persistence.AuthSessionRepository;

/**
 * Si la sesión de un token sigue abierta (ADR-006, actualización del 2026-12-07). El resultado se guarda en memoria
 * hasta {@link #REMEMBER} para no ir a la base de datos en cada petición; al cerrar una sesión se olvida apenas se
 * confirma la transacción, así que en el mismo proceso el efecto es inmediato.
 */
@Component
public class OpenSessions {

	static final Duration REMEMBER = Duration.ofSeconds(30);

	private final Cache<UUID, Boolean> known = Caffeine.newBuilder()
		.expireAfterWrite(REMEMBER)
		.maximumSize(100_000)
		.build();

	private final AuthSessionRepository sessions;

	private final Clock clock;

	OpenSessions(AuthSessionRepository sessions, Clock clock) {
		this.sessions = sessions;
		this.clock = clock;
	}

	/** Falso si la sesión no existe, se cerró o venció. */
	public boolean isOpen(UUID sessionId) {
		return known.get(sessionId,
				id -> sessions.findByJti(id).map(session -> session.isActive(clock.instant())).orElse(false));
	}

	/** Olvida lo que sabía de una sesión. Lo usa el proceso de tiempo real cuando le avisan que se cerró. */
	public void forget(UUID sessionId) {
		known.invalidate(sessionId);
	}

	/** La olvida cuando se confirme el cierre; si se olvidara antes, otra petición podría volver a leerla abierta. */
	void closed(AuthSession session) {
		UUID sessionId = session.getJti();
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			forget(sessionId);
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

			@Override
			public void afterCommit() {
				forget(sessionId);
			}

		});
	}

}
