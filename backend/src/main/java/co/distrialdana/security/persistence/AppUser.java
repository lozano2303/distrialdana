package co.distrialdana.security.persistence;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Cuenta de una persona: interna o cliente. No se borra, se desactiva con su estado. */
@Entity
@Table(schema = "security", name = "app_user")
public class AppUser {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "app_user_id")
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_status_id", nullable = false)
	private UserStatus status;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(name = "user_type", nullable = false, columnDefinition = "security.user_type_enum")
	private UserType userType;

	@Column(nullable = false, columnDefinition = "citext")
	private String email;

	@Column(name = "email_verified_at")
	private Instant emailVerifiedAt;

	@Column(name = "last_login_at")
	private Instant lastLoginAt;

	@Version
	@Column(nullable = false)
	private int version;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected AppUser() {
	}

	public AppUser(UserStatus status, UserType userType, String email) {
		this.status = status;
		this.userType = userType;
		this.email = email;
	}

	/** Activa la cuenta: el correo quedó verificado con el código. */
	public void activate(UserStatus active, Instant verifiedAt) {
		this.status = active;
		this.emailVerifiedAt = verifiedAt;
	}

	/** Cambia el correo. Queda verificado porque el cambio se confirma con un código enviado al correo nuevo. */
	public void changeEmail(String newEmail, Instant verifiedAt) {
		this.email = newEmail;
		this.emailVerifiedAt = verifiedAt;
	}

	/** El administrador cambia el estado (suspender, reactivar o desactivar). */
	public void changeStatus(UserStatus newStatus) {
		this.status = newStatus;
	}

	public void recordLogin(Instant now) {
		this.lastLoginAt = now;
	}

	public UUID getId() {
		return id;
	}

	public UserStatus getStatus() {
		return status;
	}

	public UserType getUserType() {
		return userType;
	}

	public String getEmail() {
		return email;
	}

	public Instant getEmailVerifiedAt() {
		return emailVerifiedAt;
	}

	public Instant getLastLoginAt() {
		return lastLoginAt;
	}

	public int getVersion() {
		return version;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}
