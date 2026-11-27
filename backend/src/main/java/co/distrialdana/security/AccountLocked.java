package co.distrialdana.security;

import java.time.Instant;
import java.util.UUID;

/**
 * Una cuenta superó los intentos fallidos y quedó bloqueada (02-domain/domain-events.md). {@code eventId} identifica
 * el evento: si el Outbox lo entrega dos veces, el aviso no se repite.
 */
public record AccountLocked(UUID eventId, UUID userId, Instant lockedUntil) {

	public static AccountLocked of(UUID userId, Instant lockedUntil) {
		return new AccountLocked(UUID.randomUUID(), userId, lockedUntil);
	}

}
