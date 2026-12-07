package co.distrialdana.erp;

import java.util.UUID;

/**
 * Un reporte del ERP se rechazó o no se pudo cargar: no cambió nada (02-domain/domain-events.md, HU-ERP-001).
 * Notificaciones le avisa a quien lo subió.
 *
 * @param eventId para que el mismo evento no genere dos veces el aviso
 * @param uploadedBy quien lo subió; null si llegó solo
 * @param reason por qué, sin datos de las filas
 */
public record ErpImportFailed(UUID eventId, UUID importId, String reportType, UUID uploadedBy, String fileName,
		String reason) {

	public static ErpImportFailed of(UUID importId, String reportType, UUID uploadedBy, String fileName,
			String reason) {
		return new ErpImportFailed(UUID.randomUUID(), importId, reportType, uploadedBy, fileName, reason);
	}

}
