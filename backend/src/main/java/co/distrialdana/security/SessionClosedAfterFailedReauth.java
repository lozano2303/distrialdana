package co.distrialdana.security;

import java.time.Instant;
import java.util.UUID;

/**
 * Un intento fallido de confirmar la contraseña con la sesión abierta bloqueó la cuenta, así que esa sesión se cerró:
 * quizá no era del dueño (HU-SEC-004 CA6). Reemplaza a {@link AccountLocked} en ese caso, para que el aviso diga lo
 * que pasó. {@code device} es la sesión cerrada, como la ve el dueño en sus sesiones.
 */
public record SessionClosedAfterFailedReauth(UUID eventId, UUID userId, String device, Instant lockedUntil) {

	public static SessionClosedAfterFailedReauth of(UUID userId, String device, Instant lockedUntil) {
		return new SessionClosedAfterFailedReauth(UUID.randomUUID(), userId, device, lockedUntil);
	}

}
