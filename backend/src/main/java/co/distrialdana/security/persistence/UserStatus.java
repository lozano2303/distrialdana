package co.distrialdana.security.persistence;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Catálogo de estados de la cuenta. Se carga con una migración y no se edita desde la aplicación. */
@Entity
@Table(schema = "security", name = "user_status")
public class UserStatus {

	@Id
	@Column(name = "user_status_id")
	private Short id;

	@Column(nullable = false, length = 30)
	private String code;

	@Column(nullable = false, length = 60)
	private String name;

	@Column(nullable = false, length = 150)
	private String description;

	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private Instant createdAt;

	protected UserStatus() {
	}

	public Short getId() {
		return id;
	}

	public String getCode() {
		return code;
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
