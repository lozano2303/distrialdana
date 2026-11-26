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

/** Contraseña de la cuenta. Quien entra solo con Google no tiene fila aquí. */
@Entity
@Table(schema = "security", name = "login_credentials")
public class LoginCredentials {

	@Id
	@Column(name = "app_user_id")
	private UUID id;

	@MapsId
	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "app_user_id")
	private AppUser appUser;

	@Column(name = "password_hash", length = 255, nullable = false)
	private String passwordHash;

	@CreationTimestamp
	@Column(name = "password_changed_at", nullable = false)
	private Instant passwordChangedAt;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected LoginCredentials() {
	}

	public LoginCredentials(AppUser appUser, String passwordHash) {
		this.appUser = appUser;
		this.passwordHash = passwordHash;
	}

	public void changePassword(String newHash, Instant now) {
		this.passwordHash = newHash;
		this.passwordChangedAt = now;
	}

	public UUID getId() {
		return id;
	}

	public AppUser getAppUser() {
		return appUser;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public Instant getPasswordChangedAt() {
		return passwordChangedAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}
