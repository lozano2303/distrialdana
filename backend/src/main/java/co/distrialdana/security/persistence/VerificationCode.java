package co.distrialdana.security.persistence;

import java.net.InetAddress;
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

/** Código de 6 dígitos enviado por correo; se guarda solo su hash. */
@Entity
@Table(schema = "security", name = "verification_code")
public class VerificationCode {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "verification_code_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "app_user_id", nullable = false)
	private AppUser appUser;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(name = "purpose", nullable = false, columnDefinition = "security.verification_purpose_enum")
	private VerificationPurpose purpose;

	@Column(name = "code_hash", length = 255, nullable = false)
	private String codeHash;

	@Column(name = "target_email", columnDefinition = "citext")
	private String targetEmail;

	@Column(name = "attempts", nullable = false)
	private short attempts;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "used_at")
	private Instant usedAt;

	@Column(name = "ip_address", columnDefinition = "inet")
	private InetAddress ipAddress;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected VerificationCode() {
	}

	public VerificationCode(AppUser appUser, VerificationPurpose purpose, String codeHash, String targetEmail, Instant expiresAt, InetAddress ipAddress) {
		this.appUser = appUser;
		this.purpose = purpose;
		this.codeHash = codeHash;
		this.targetEmail = targetEmail;
		this.expiresAt = expiresAt;
		this.ipAddress = ipAddress;
	}

	/** Máximo de intentos fallidos: al llegar aquí el código deja de servir (security-rules.md). */
	public static final int MAX_ATTEMPTS = 5;

	/** Todavía sirve: no se usó, no venció y no llegó al máximo de intentos. */
	public boolean isUsable(Instant now) {
		return usedAt == null && now.isBefore(expiresAt) && attempts < MAX_ATTEMPTS;
	}

	public void registerFailedAttempt() {
		attempts++;
	}

	public void markUsed(Instant now) {
		this.usedAt = now;
	}

	/**
	 * Lo vence antes de tiempo, cuando se emite uno nuevo del mismo propósito. Solo si "ahora" es posterior a su
	 * creación: la base exige expires_at &gt; created_at. Aunque no se pueda vencer, ya no sirve, porque solo
	 * cuenta el último código emitido.
	 */
	public void expire(Instant now) {
		if (now.isBefore(expiresAt) && createdAt != null && now.isAfter(createdAt)) {
			this.expiresAt = now;
		}
	}

	public Long getId() {
		return id;
	}

	public AppUser getAppUser() {
		return appUser;
	}

	public VerificationPurpose getPurpose() {
		return purpose;
	}

	public String getCodeHash() {
		return codeHash;
	}

	public String getTargetEmail() {
		return targetEmail;
	}

	public short getAttempts() {
		return attempts;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public Instant getUsedAt() {
		return usedAt;
	}

	public InetAddress getIpAddress() {
		return ipAddress;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
