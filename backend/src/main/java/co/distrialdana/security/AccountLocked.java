package co.distrialdana.security;

import java.time.Instant;
import java.util.UUID;

/** Una cuenta superó los intentos fallidos y quedó bloqueada (02-domain/domain-events.md). */
public record AccountLocked(UUID userId, Instant lockedUntil) {
}
