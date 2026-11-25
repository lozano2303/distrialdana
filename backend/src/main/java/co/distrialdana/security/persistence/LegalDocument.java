package co.distrialdana.security.persistence;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Versión publicada de un documento legal. No se edita: cada cambio es una versión nueva. */
@Entity
@Table(schema = "security", name = "legal_document")
public class LegalDocument {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "legal_document_id")
	private Long id;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(name = "document_type", nullable = false, columnDefinition = "security.legal_document_type_enum")
	private LegalDocumentType documentType;

	@Column(name = "version", length = 20, nullable = false)
	private String version;

	@Column(name = "title", length = 150, nullable = false)
	private String title;

	@Column(name = "content_url", length = 500, nullable = false)
	private String contentUrl;

	@Column(name = "effective_from", nullable = false)
	private Instant effectiveFrom;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected LegalDocument() {
	}

	public LegalDocument(LegalDocumentType documentType, String version, String title, String contentUrl, Instant effectiveFrom) {
		this.documentType = documentType;
		this.version = version;
		this.title = title;
		this.contentUrl = contentUrl;
		this.effectiveFrom = effectiveFrom;
	}

	public Long getId() {
		return id;
	}

	public LegalDocumentType getDocumentType() {
		return documentType;
	}

	public String getVersion() {
		return version;
	}

	public String getTitle() {
		return title;
	}

	public String getContentUrl() {
		return contentUrl;
	}

	public Instant getEffectiveFrom() {
		return effectiveFrom;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
