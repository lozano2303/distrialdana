package co.distrialdana.security.service;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonRawValue;

/** Una entrada de la auditoría. Los valores de antes y después salen como objetos JSON, tal como se guardaron. */
public record AuditEntryView(UUID userId, String module, String action, String entityName, String entityId,
		@JsonRawValue String oldValues, @JsonRawValue String newValues, Instant createdAt) {
}
