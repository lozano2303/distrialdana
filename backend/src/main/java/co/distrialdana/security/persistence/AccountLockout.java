package co.distrialdana.security.persistence;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/** Fallos recientes de una cuenta: 5 en 15 minutos la bloquean 15 minutos. */
@Entity
@Table(schema = "security", name = "account_lockout")
public class AccountLockout {

	@Id
	@Column(name = "app_user_id")
	private UUID id;

	@MapsId
	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "app_user_id")
	private AppUser appUser;

	@Column(name = "failed_attempts", nullable = false)
	private short failedAttempts;

	@Column(name = "window_started_at")
	private Instant windowStartedAt;

	@Column(name = "locked_until")
	private Instant lockedUntil;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected AccountLockout() {
	}

	public AccountLockout(AppUser appUser) {
		this.appUser = appUser;
	}

	public UUID getId() {
		return id;
	}

	public AppUser getAppUser() {
		return appUser;
	}

	public short getFailedAttempts() {
		return failedAttempts;
	}

	public Instant getWindowStartedAt() {
		return windowStartedAt;
	}

	public Instant getLockedUntil() {
		return lockedUntil;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}
