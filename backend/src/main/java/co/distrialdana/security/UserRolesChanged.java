package co.distrialdana.security;

import java.util.List;
import java.util.UUID;

/** Un administrador cambió los roles de una cuenta. {@code added} y {@code removed} llevan los nombres de los roles. */
public record UserRolesChanged(UUID eventId, UUID userId, List<String> added, List<String> removed) {

	public UserRolesChanged {
		added = List.copyOf(added);
		removed = List.copyOf(removed);
	}

	public static UserRolesChanged of(UUID userId, List<String> added, List<String> removed) {
		return new UserRolesChanged(UUID.randomUUID(), userId, added, removed);
	}

}
