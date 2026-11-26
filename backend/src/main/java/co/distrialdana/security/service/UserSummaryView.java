package co.distrialdana.security.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Un usuario como lo ve el administrador (UserSummary en el contrato). */
public record UserSummaryView(UUID userId, String email, String firstName, String lastName, String userType,
		String status, List<String> roles, Instant lastLoginAt, Instant lockedUntil) {

	public UserSummaryView {
		roles = List.copyOf(roles);
	}

}
