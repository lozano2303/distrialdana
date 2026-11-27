package co.distrialdana.security;

import java.time.Instant;
import java.util.UUID;

/** Cambió la contraseña de una cuenta: la cambió su dueño, la recuperó con un código o la puso por primera vez. */
public record PasswordChanged(UUID eventId, UUID userId, Instant changedAt) {

	public static PasswordChanged of(UUID userId, Instant changedAt) {
		return new PasswordChanged(UUID.randomUUID(), userId, changedAt);
	}

}
