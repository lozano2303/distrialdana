package co.distrialdana.security.persistence;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Permiso con la forma modulo.accion, por ejemplo purchase_order.approve. */
@Entity
@Table(schema = "security", name = "permission")
public class Permission {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "permission_id")
	private Long id;

	@Column(name = "code", length = 50, nullable = false)
	private String code;

	@Column(name = "name", length = 80, nullable = false)
	private String name;

	@Column(name = "module", length = 40, nullable = false)
	private String module;

	@Column(name = "description", length = 150, nullable = false)
	private String description;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected Permission() {
	}

	public Permission(String code, String name, String module, String description) {
		this.code = code;
		this.name = name;
		this.module = module;
		this.description = description;
	}

	public Long getId() {
		return id;
	}

	public String getCode() {
		return code;
	}

	public String getName() {
		return name;
	}

	public String getModule() {
		return module;
	}

	public String getDescription() {
		return description;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
