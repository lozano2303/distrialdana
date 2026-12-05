package co.distrialdana.customers.persistence;

import java.time.Instant;
import java.util.UUID;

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

/** Un cliente nuevo o unos datos que cambiaron, para que cartera los cargue en el ERP (HU-CUS-002 CA6 a CA8). */
@Entity
@Table(schema = "customers", name = "erp_change")
public class ErpChange {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "erp_change_id")
	private Long id;

	@Column(name = "customer_id", nullable = false, updatable = false)
	private UUID customerId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.NAMED_ENUM)
	@Column(name = "change_type", nullable = false, updatable = false,
			columnDefinition = "customers.erp_change_type_enum")
	private ErpChangeType changeType;

	/** JSON: [{field, erpValue, newValue}]. */
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false, updatable = false, columnDefinition = "jsonb")
	private String changes;

	@Column(name = "business_registration_id", updatable = false)
	private UUID registrationId;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected ErpChange() {
	}

	public ErpChange(UUID customerId, ErpChangeType changeType, String changes, UUID registrationId) {
		this.customerId = customerId;
		this.changeType = changeType;
		this.changes = changes;
		this.registrationId = registrationId;
	}

	public Long getId() {
		return id;
	}

}
