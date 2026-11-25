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

/** Cada intento de inicio de sesión, con éxito o sin él. */
@Entity
@Table(schema = "security", name = "login_attempt")
public class LoginAttempt {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "login_attempt_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "app_user_id")
	private AppUser appUser;

	@Column(name = "email_attempted", nullable = false, columnDefinition = "citext")
	private String emailAttempted;

	@Column(name = "is_successful", nullable = false)
	private boolean successful;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(name = "failure_reason", columnDefinition = "security.login_failure_reason_enum")
	private LoginFailureReason failureReason;

	@Column(name = "ip_address", columnDefinition = "inet")
	private InetAddress ipAddress;

	@Column(name = "user_agent", length = 255)
	private String userAgent;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected LoginAttempt() {
	}

	public LoginAttempt(AppUser appUser, String emailAttempted, boolean successful, LoginFailureReason failureReason, InetAddress ipAddress, String userAgent) {
		this.appUser = appUser;
		this.emailAttempted = emailAttempted;
		this.successful = successful;
		this.failureReason = failureReason;
		this.ipAddress = ipAddress;
		this.userAgent = userAgent;
	}

	public Long getId() {
		return id;
	}

	public AppUser getAppUser() {
		return appUser;
	}

	public String getEmailAttempted() {
		return emailAttempted;
	}

	public boolean isSuccessful() {
		return successful;
	}

	public LoginFailureReason getFailureReason() {
		return failureReason;
	}

	public InetAddress getIpAddress() {
		return ipAddress;
	}

	public String getUserAgent() {
		return userAgent;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
