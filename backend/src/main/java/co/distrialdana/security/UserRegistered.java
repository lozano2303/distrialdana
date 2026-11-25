package co.distrialdana.security;

import java.util.UUID;

/** Se creó una cuenta (02-domain/domain-events.md). La escucha Clientes para vincularla con un cliente. */
public record UserRegistered(UUID userId) {
}
