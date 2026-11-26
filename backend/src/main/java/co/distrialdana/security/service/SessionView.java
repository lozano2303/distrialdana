package co.distrialdana.security.service;

import java.time.Instant;
import java.util.UUID;

/** Una sesión abierta, como la ve su dueño: sin la IP completa ni el User-Agent crudo. */
public record SessionView(UUID sessionId, String device, String approximateIp, Instant createdAt, Instant expiresAt,
		boolean current) {
}
