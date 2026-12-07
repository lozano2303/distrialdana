package co.distrialdana.erp;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Terminó de cargar un reporte del ERP, con o sin inconsistencias (02-domain/domain-events.md, HU-ERP-001). Cada módulo
 * ya actualizó lo suyo dentro de la importación; el evento sirve para saber la fecha de corte de los datos.
 *
 * @param eventId para que el mismo evento no se procese dos veces
 * @param reportType customers_master, sales, current_routes, products_master o stock
 */
public record ErpImportCompleted(UUID eventId, UUID importId, String reportType, LocalDate cutoffDate,
		boolean withIssues) {

	public static ErpImportCompleted of(UUID importId, String reportType, LocalDate cutoffDate, boolean withIssues) {
		return new ErpImportCompleted(UUID.randomUUID(), importId, reportType, cutoffDate, withIssues);
	}

}
