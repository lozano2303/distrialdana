package co.distrialdana.locations.persistence;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Una agencia de la empresa. No se borra: se desactiva. Su cobertura vive en agency_coverage. */
@Entity
@Table(schema = "locations", name = "agency")
public class Agency {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "agency_id")
	private Short id;

	@Column(nullable = false, length = 80)
	private String name;

	@Column(name = "municipality_id", nullable = false)
	private short municipalityId;

	@Column(name = "is_headquarters", nullable = false)
	private boolean headquarters;

	@Column(name = "is_active", nullable = false)
	private boolean active = true;

	@Column(name = "updated_by")
	private UUID updatedBy;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Agency() {
	}

	public Agency(String name, short municipalityId, boolean headquarters, UUID updatedBy) {
		this.name = name;
		this.municipalityId = municipalityId;
		this.headquarters = headquarters;
		this.updatedBy = updatedBy;
	}

	public void update(String name, short municipalityId, boolean headquarters, boolean active, UUID updatedBy) {
		this.name = name;
		this.municipalityId = municipalityId;
		this.headquarters = headquarters;
		this.active = active;
		this.updatedBy = updatedBy;
	}

	public Short getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public short getMunicipalityId() {
		return municipalityId;
	}

	public boolean isHeadquarters() {
		return headquarters;
	}

	public boolean isActive() {
		return active;
	}

	public UUID getUpdatedBy() {
		return updatedBy;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}
