package co.distrialdana.customers.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Una sucursal del negocio. Al aprobar el registro queda unida a un cliente del ERP. */
@Entity
@Table(schema = "customers", name = "business_registration_branch")
public class BusinessRegistrationBranch {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "business_registration_branch_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "business_registration_id", nullable = false, updatable = false)
	private BusinessRegistration registration;

	@Column(nullable = false, length = 200)
	private String address;

	@Column(length = 60)
	private String neighborhood;

	@Column(name = "municipality_id", nullable = false)
	private short municipalityId;

	@Column(precision = 9, scale = 6)
	private BigDecimal latitude;

	@Column(precision = 9, scale = 6)
	private BigDecimal longitude;

	@Column(name = "customer_id")
	private UUID customerId;

	/** Por qué la deshabilitó un administrador; null si está habilitada. La escribe CustomerBranchService. */
	@Column(name = "disabled_reason", insertable = false, updatable = false)
	private String disabledReason;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected BusinessRegistrationBranch() {
	}

	BusinessRegistrationBranch(BusinessRegistration registration, String address, String neighborhood,
			short municipalityId, BigDecimal latitude, BigDecimal longitude) {
		this.registration = registration;
		this.address = address;
		this.neighborhood = neighborhood;
		this.municipalityId = municipalityId;
		this.latitude = latitude;
		this.longitude = longitude;
	}

	/** Al aprobar: el cliente del ERP de esta sucursal. */
	public void linkTo(UUID customer) {
		customerId = customer;
	}

	public Long getId() {
		return id;
	}

	public String getAddress() {
		return address;
	}

	public String getNeighborhood() {
		return neighborhood;
	}

	public short getMunicipalityId() {
		return municipalityId;
	}

	public BigDecimal getLatitude() {
		return latitude;
	}

	public BigDecimal getLongitude() {
		return longitude;
	}

	public UUID getCustomerId() {
		return customerId;
	}

	public String getDisabledReason() {
		return disabledReason;
	}

}
