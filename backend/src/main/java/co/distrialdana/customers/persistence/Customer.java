package co.distrialdana.customers.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Un cliente del ERP. El código, el estado y la agencia son del ERP; la dirección, el teléfono, el correo y la ubicación
 * los manda el registro aprobado hasta que el ERP se actualice (02-domain/entities-and-rules.md).
 */
@Entity
@Table(schema = "customers", name = "customer")
public class Customer {

	@Id
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	@Column(name = "customer_id")
	private UUID id;

	@Column(name = "erp_code", nullable = false, length = 30)
	private String erpCode;

	@Column(name = "business_name", nullable = false, length = 150)
	private String businessName;

	@Column(name = "tax_id", length = 20)
	private String taxId;

	@Column(length = 254)
	private String email;

	@Column(length = 30)
	private String phone;

	@Column(name = "agency_id", nullable = false)
	private short agencyId;

	@Column(name = "municipality_id")
	private Short municipalityId;

	/** Zona o barrio: el del registro aprobado o, si no hay, el del ERP. */
	@Column(length = 60)
	private String zone;

	@Column(length = 200)
	private String address;

	@Column(precision = 9, scale = 6)
	private BigDecimal latitude;

	@Column(precision = 9, scale = 6)
	private BigDecimal longitude;

	@Column(name = "is_active", nullable = false)
	private boolean active = true;

	@Version
	@Column(nullable = false)
	private int version;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Customer() {
	}

	/** Un cliente que cartera acaba de crear en el ERP, con los datos del registro. */
	public Customer(String erpCode, String businessName, String taxId, String email, String phone, short agencyId,
			short municipalityId, String address, String zone, BigDecimal latitude, BigDecimal longitude) {
		this.erpCode = erpCode;
		this.businessName = businessName;
		this.taxId = taxId;
		this.email = email;
		this.phone = phone;
		this.agencyId = agencyId;
		this.municipalityId = municipalityId;
		this.address = address;
		this.zone = zone;
		this.latitude = latitude;
		this.longitude = longitude;
	}

	/** Lo que manda el registro aprobado. */
	public void updateContact(String address, String zone, String phone, String email, BigDecimal latitude,
			BigDecimal longitude) {
		this.address = address;
		this.zone = zone;
		this.phone = phone;
		this.email = email;
		this.latitude = latitude;
		this.longitude = longitude;
	}

	public UUID getId() {
		return id;
	}

	public String getErpCode() {
		return erpCode;
	}

	public String getBusinessName() {
		return businessName;
	}

	/** Null si el ERP trae un municipio que no está en el catálogo. */
	public Short getMunicipalityId() {
		return municipalityId;
	}

	public String getEmail() {
		return email;
	}

	public String getPhone() {
		return phone;
	}

	public String getAddress() {
		return address;
	}

	public String getZone() {
		return zone;
	}

	public BigDecimal getLatitude() {
		return latitude;
	}

	public BigDecimal getLongitude() {
		return longitude;
	}

}
