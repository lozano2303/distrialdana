package co.distrialdana.security.persistence;

import java.time.Instant;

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

/** Cuenta de Google vinculada a un usuario. */
@Entity
@Table(schema = "security", name = "oauth_account")
public class OAuthAccount {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "oauth_account_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "app_user_id", nullable = false)
	private AppUser appUser;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(name = "provider", nullable = false, columnDefinition = "security.oauth_provider_enum")
	private OAuthProvider provider;

	@Column(name = "provider_user_id", length = 100, nullable = false)
	private String providerUserId;

	@Column(name = "email", columnDefinition = "citext")
	private String email;

	@Column(name = "last_used_at")
	private Instant lastUsedAt;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected OAuthAccount() {
	}

	public OAuthAccount(AppUser appUser, OAuthProvider provider, String providerUserId, String email) {
		this.appUser = appUser;
		this.provider = provider;
		this.providerUserId = providerUserId;
		this.email = email;
	}

	/** Cada inicio de sesión guarda cuándo y con qué correo lo reportó Google, que puede cambiar. */
	public void recordUse(String reportedEmail, Instant now) {
		this.email = reportedEmail;
		this.lastUsedAt = now;
	}

	public Long getId() {
		return id;
	}

	public AppUser getAppUser() {
		return appUser;
	}

	public OAuthProvider getProvider() {
		return provider;
	}

	public String getProviderUserId() {
		return providerUserId;
	}

	public String getEmail() {
		return email;
	}

	public Instant getLastUsedAt() {
		return lastUsedAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
