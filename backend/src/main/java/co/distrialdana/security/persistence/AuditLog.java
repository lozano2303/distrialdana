package co.distrialdana.security.persistence;

import java.net.InetAddress;
import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Registro de auditoría de todos los módulos (RNF-AUD-01). Nunca se borra. */
@Entity
@Table(schema = "security", name = "audit_log")
public class AuditLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "audit_log_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "app_user_id")
	private AppUser appUser;

	@Column(name = "module", length = 40, nullable = false)
	private String module;

	@Column(name = "action", length = 50, nullable = false)
	private String action;

	@Column(name = "entity_name", length = 60, nullable = false)
	private String entityName;

	@Column(name = "entity_id", length = 40, nullable = false)
	private String entityId;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "old_values", columnDefinition = "jsonb")
	private String oldValues;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "new_values", columnDefinition = "jsonb")
	private String newValues;

	@Column(name = "ip_address", columnDefinition = "inet")
	private InetAddress ipAddress;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected AuditLog() {
	}

	public AuditLog(AppUser appUser, String module, String action, String entityName, String entityId, String oldValues, String newValues, InetAddress ipAddress) {
		this.appUser = appUser;
		this.module = module;
		this.action = action;
		this.entityName = entityName;
		this.entityId = entityId;
		this.oldValues = oldValues;
		this.newValues = newValues;
		this.ipAddress = ipAddress;
	}

	public Long getId() {
		return id;
	}

	public AppUser getAppUser() {
		return appUser;
	}

	public String getModule() {
		return module;
	}

	public String getAction() {
		return action;
	}

	public String getEntityName() {
		return entityName;
	}

	public String getEntityId() {
		return entityId;
	}

	public String getOldValues() {
		return oldValues;
	}

	public String getNewValues() {
		return newValues;
	}

	public InetAddress getIpAddress() {
		return ipAddress;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
