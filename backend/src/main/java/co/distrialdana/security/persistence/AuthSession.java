package co.distrialdana.security.persistence;

import java.net.InetAddress;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Sesión iniciada. Se guarda el jti del JWT, nunca el token. */
@Entity
@Table(schema = "security", name = "auth_session")
public class AuthSession {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "auth_session_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "app_user_id", nullable = false)
	private AppUser appUser;

	@Column(name = "jti", nullable = false)
	private UUID jti;

	@Column(name = "ip_address", columnDefinition = "inet")
	private InetAddress ipAddress;

	@Column(name = "user_agent", length = 255)
	private String userAgent;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(name = "revoke_reason", columnDefinition = "security.session_revoke_reason_enum")
	private SessionRevokeReason revokeReason;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected AuthSession() {
	}

	public AuthSession(AppUser appUser, UUID jti, InetAddress ipAddress, String userAgent, Instant expiresAt) {
		this.appUser = appUser;
		this.jti = jti;
		this.ipAddress = ipAddress;
		this.userAgent = userAgent;
		this.expiresAt = expiresAt;
	}

	public Long getId() {
		return id;
	}

	public AppUser getAppUser() {
		return appUser;
	}

	public UUID getJti() {
		return jti;
	}

	public InetAddress getIpAddress() {
		return ipAddress;
	}

	public String getUserAgent() {
		return userAgent;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public Instant getRevokedAt() {
		return revokedAt;
	}

	public SessionRevokeReason getRevokeReason() {
		return revokeReason;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
