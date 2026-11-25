package co.distrialdana.security.persistence;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

/** Rol asignado a un usuario. Asignarlo o quitarlo queda en la auditoría. */
@Entity
@Table(schema = "security", name = "user_role")
public class UserRole {

	@EmbeddedId
	private UserRoleId id;

	@MapsId("appUserId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "app_user_id")
	private AppUser appUser;

	@MapsId("roleId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "role_id")
	private Role role;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "assigned_by")
	private AppUser assignedBy;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected UserRole() {
	}

	public UserRole(AppUser appUser, Role role, AppUser assignedBy) {
		this.id = new UserRoleId(appUser.getId(), role.getId());
		this.appUser = appUser;
		this.role = role;
		this.assignedBy = assignedBy;
	}

	public UserRoleId getId() {
		return id;
	}

	public AppUser getAppUser() {
		return appUser;
	}

	public Role getRole() {
		return role;
	}

	public AppUser getAssignedBy() {
		return assignedBy;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
