package co.distrialdana.security.persistence;

import java.net.InetAddress;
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

/** Evidencia de que un usuario aceptó una versión de un documento legal. Nunca se borra. */
@Entity
@Table(schema = "security", name = "policy_acceptance")
public class PolicyAcceptance {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "policy_acceptance_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "app_user_id", nullable = false)
	private AppUser appUser;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "legal_document_id", nullable = false)
	private LegalDocument legalDocument;

	@Column(name = "ip_address", columnDefinition = "inet")
	private InetAddress ipAddress;

	@Column(name = "user_agent", length = 255)
	private String userAgent;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected PolicyAcceptance() {
	}

	public PolicyAcceptance(AppUser appUser, LegalDocument legalDocument, InetAddress ipAddress, String userAgent) {
		this.appUser = appUser;
		this.legalDocument = legalDocument;
		this.ipAddress = ipAddress;
		this.userAgent = userAgent;
	}

	public Long getId() {
		return id;
	}

	public AppUser getAppUser() {
		return appUser;
	}

	public LegalDocument getLegalDocument() {
		return legalDocument;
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
