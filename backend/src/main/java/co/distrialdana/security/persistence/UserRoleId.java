package co.distrialdana.security.persistence;

import java.io.Serializable;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Llave de {@link UserRole}: el usuario y el rol. */
@Embeddable
public record UserRoleId(
		@Column(name = "app_user_id") UUID appUserId,
		@Column(name = "role_id") Long roleId) implements Serializable {
}
