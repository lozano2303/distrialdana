package co.distrialdana.security.persistence;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/** Datos personales (Ley 1581 de 2012). Solo se guardan después de aceptar la política. */
@Entity
@Table(schema = "security", name = "user_profile")
public class UserProfile {

	@Id
	@Column(name = "app_user_id")
	private UUID id;

	@MapsId
	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "app_user_id")
	private AppUser appUser;

	@Column(name = "first_name", length = 80, nullable = false)
	private String firstName;

	@Column(name = "last_name", length = 80, nullable = false)
	private String lastName;

	@Column(name = "document_type", length = 10)
	private String documentType;

	@Column(name = "document_number", length = 20)
	private String documentNumber;

	@Column(name = "phone", length = 20)
	private String phone;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@UpdateTimestamp
	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected UserProfile() {
	}

	public UserProfile(AppUser appUser, String firstName, String lastName) {
		this.appUser = appUser;
		this.firstName = firstName;
		this.lastName = lastName;
	}

	/** Reemplaza los datos editables. El documento va completo (tipo y número) o vacío. */
	public void update(String firstName, String lastName, String documentType, String documentNumber, String phone) {
		this.firstName = firstName;
		this.lastName = lastName;
		this.documentType = documentType;
		this.documentNumber = documentNumber;
		this.phone = phone;
	}

	public UUID getId() {
		return id;
	}

	public AppUser getAppUser() {
		return appUser;
	}

	public String getFirstName() {
		return firstName;
	}

	public String getLastName() {
		return lastName;
	}

	public String getDocumentType() {
		return documentType;
	}

	public String getDocumentNumber() {
		return documentNumber;
	}

	public String getPhone() {
		return phone;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}
