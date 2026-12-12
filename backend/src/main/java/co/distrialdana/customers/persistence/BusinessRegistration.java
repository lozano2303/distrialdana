package co.distrialdana.customers.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * El registro con el que una cuenta de cliente queda unida a su negocio (HU-CUS-002, Q-017). El cliente lo escribe
 * desde cero; el cruce con el ERP lo hace el personal.
 */
@Entity
@Table(schema = "customers", name = "business_registration")
public class BusinessRegistration {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "business_registration_id")
	private UUID id;

	@Column(name = "app_user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "document_type", nullable = false, length = 30)
	private String documentType;

	@Column(name = "tax_id", nullable = false, length = 20)
	private String taxId;

	@Column(name = "legal_name", nullable = false, length = 150)
	private String legalName;

	@Column(name = "business_name", nullable = false, length = 150)
	private String businessName;

	@Column(nullable = false, length = 30)
	private String phone;

	@Column(nullable = false, length = 254)
	private String email;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(nullable = false, columnDefinition = "customers.registration_status_enum")
	private RegistrationStatus status = RegistrationStatus.pending;

	@Column(name = "quick_review_requested_at")
	private Instant quickReviewRequestedAt;

	@Column(name = "reviewed_by")
	private UUID reviewedBy;

	@Column(name = "reviewed_at")
	private Instant reviewedAt;

	@Column(name = "review_note", length = 250)
	private String reviewNote;

	/** Cambia con cada revisión y con el contacto: de aquí sale el ETag. La verificación rápida no la cambia. */
	@Version
	@Column(nullable = false)
	private int version;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@OneToMany(mappedBy = "registration", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	private List<BusinessRegistrationBranch> branches = new ArrayList<>();

	protected BusinessRegistration() {
	}

	public BusinessRegistration(UUID userId, String documentType, String taxId, String legalName,
			String businessName, String phone, String email) {
		this.userId = userId;
		this.documentType = documentType;
		this.taxId = taxId;
		this.legalName = legalName;
		this.businessName = businessName;
		this.phone = phone;
		this.email = email;
	}

	public BusinessRegistrationBranch addBranch(String address, String neighborhood, short municipalityId,
			BigDecimal latitude, BigDecimal longitude) {
		BusinessRegistrationBranch branch = new BusinessRegistrationBranch(this, address, neighborhood, municipalityId,
				latitude, longitude);
		branches.add(branch);
		return branch;
	}

	/** Se aprobó el cambio de la información principal (HU-CUS-005). */
	public void rename(String newLegalName, String newBusinessName) {
		legalName = newLegalName;
		businessName = newBusinessName;
	}

	/** Cada sucursal quedó unida a su cliente del ERP. */
	public void approve(UUID reviewer, Instant at) {
		review(RegistrationStatus.approved, reviewer, at, null);
	}

	/** El negocio no está en el ERP: lo crea cartera. */
	public void sendToCredit() {
		status = RegistrationStatus.new_customer;
	}

	/** Rechaza el registro, o lo retira si ya estaba aprobado. */
	public void reject(UUID reviewer, Instant at, String note) {
		review(status == RegistrationStatus.approved ? RegistrationStatus.revoked : RegistrationStatus.rejected,
				reviewer, at, note);
	}

	private void review(RegistrationStatus newStatus, UUID reviewer, Instant at, String note) {
		status = newStatus;
		reviewedBy = reviewer;
		reviewedAt = at;
		reviewNote = note;
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
	}

	public String getDocumentType() {
		return documentType;
	}

	public String getTaxId() {
		return taxId;
	}

	public String getLegalName() {
		return legalName;
	}

	public String getPhone() {
		return phone;
	}

	public String getEmail() {
		return email;
	}

	public int getVersion() {
		return version;
	}

	public String getBusinessName() {
		return businessName;
	}

	public RegistrationStatus getStatus() {
		return status;
	}

	public Instant getQuickReviewRequestedAt() {
		return quickReviewRequestedAt;
	}

	public String getReviewNote() {
		return reviewNote;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public List<BusinessRegistrationBranch> getBranches() {
		return List.copyOf(branches);
	}

}
