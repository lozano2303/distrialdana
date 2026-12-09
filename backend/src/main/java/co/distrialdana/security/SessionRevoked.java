package co.distrialdana.security;

import java.util.UUID;

/**
 * Se cerró una sesión, por cualquier motivo: cierre, cambio de contraseña, acción del administrador o token de
 * renovación reusado. Se publica dentro de la transacción del cierre; el proceso de tiempo real cierra su conexión
 * (ADR-006). {@code accountDisabled} dice si fue porque la cuenta se suspendió o se desactivó, para avisarlo distinto.
 */
public record SessionRevoked(UUID userId, UUID sessionId, boolean accountDisabled) {
}
