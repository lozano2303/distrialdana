package co.distrialdana.security.persistence;

import java.time.Duration;
import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Token de renovación; rota en cada uso y se guarda solo su hash. */
@Entity
@Table(schema = "security", name = "refresh_token")
public class RefreshToken {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "refresh_token_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "auth_session_id", nullable = false)
	private AuthSession session;

	@Column(name = "token_hash", length = 255, nullable = false)
	private String tokenHash;

	// Solo el id: el token nuevo no se navega desde aquí. La llave foránea sigue en la base
	@Column(name = "replaced_by_id")
	private Long replacedById;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected RefreshToken() {
	}

	public RefreshToken(AuthSession session, String tokenHash, Instant expiresAt) {
		this.session = session;
		this.tokenHash = tokenHash;
		this.expiresAt = expiresAt;
	}

	/** 7 días, sin pasar el vencimiento de la sesión (ADR-006). */
	public static final Duration VALIDITY = Duration.ofDays(7);

	/** Ya se usó o se revocó: si vuelve a llegar, es señal de robo. */
	public boolean isSpent() {
		return replacedById != null || revokedAt != null;
	}

	public boolean isExpired(Instant now) {
		return !now.isBefore(expiresAt);
	}

	/** Al usarlo se cambia por uno nuevo y deja de servir. */
	public void replaceWith(RefreshToken next, Instant now) {
		this.replacedById = next.getId();
		this.revokedAt = now;
	}

	public void revoke(Instant now) {
		if (revokedAt == null) {
			this.revokedAt = now;
		}
	}

	public Long getId() {
		return id;
	}

	public AuthSession getSession() {
		return session;
	}

	public String getTokenHash() {
		return tokenHash;
	}

	public Long getReplacedById() {
		return replacedById;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public Instant getRevokedAt() {
		return revokedAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
