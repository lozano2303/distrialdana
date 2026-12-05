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

	@Column(name = "review_note", length = 250)
	private String reviewNote;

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

	public void addBranch(String address, String neighborhood, short municipalityId, BigDecimal latitude,
			BigDecimal longitude) {
		branches.add(new BusinessRegistrationBranch(this, address, neighborhood, municipalityId, latitude, longitude));
	}

	public UUID getId() {
		return id;
	}

	public UUID getUserId() {
		return userId;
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
