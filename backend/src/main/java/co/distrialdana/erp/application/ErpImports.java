package co.distrialdana.erp.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import co.distrialdana.erp.application.ImportStore.ImportRow;
import co.distrialdana.erp.application.ImportStore.Page;
import co.distrialdana.erp.application.ReportFiles.ReportFile;
import co.distrialdana.erp.domain.ImportStatus;
import co.distrialdana.erp.domain.Issue;
import co.distrialdana.erp.domain.IssueSeverity;
import co.distrialdana.erp.domain.ReportType;
import co.distrialdana.platform.ApiException;

/**
 * Subir y consultar las importaciones del ERP (HU-ERP-001). La importación queda en espera y la procesa el worker
 * ({@link ImportProcessing}).
 */
@Service
@PrimaryPort
public class ErpImports {

	/** Las fechas de corte son días de Colombia. */
	static final ZoneId ZONE = ZoneId.of("America/Bogota");

	private final ImportStore store;

	private final ReportFiles files;

	private final Clock clock;

	ErpImports(ImportStore store, ReportFiles files, Clock clock) {
		this.store = store;
		this.files = files;
		this.clock = clock;
	}

	/**
	 * Deja el reporte en espera. 422 si el tipo todavía no se importa, la fecha es futura o el archivo no sirve; 409 si
	 * el mismo archivo ya se importó con ese tipo.
	 */
	@Transactional
	public ImportRow start(UUID adminId, ReportType type, UUID fileId, LocalDate cutoffDate) {
		if (!type.isAvailable()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "report_type_not_available",
					"Ese reporte todavía no se importa", "Por ahora solo se importa el maestro de clientes.");
		}
		LocalDate today = LocalDate.now(clock.withZone(ZONE));
		if (cutoffDate != null && cutoffDate.isAfter(today)) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_cutoff_date",
					"La fecha de corte es futura", "La fecha de corte no puede ser después de hoy.");
		}
		ReportFile file = files.find(fileId)
			.filter(found -> !found.alreadyUsed())
			.orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "file_not_usable",
					"Ese archivo no sirve",
					"Sube el reporte en Excel con la categoría erp_report; cada archivo se importa una sola vez."));
		store.sameFile(type, file.sha256()).ifPresent(previous -> {
			throw new ApiException(HttpStatus.CONFLICT, "already_imported", "Ese archivo ya se importó",
					"Es el mismo archivo de la importación " + previous + ".");
		});
		UUID importId = store.create(type, file.fileId(), file.name(), file.sha256(),
				cutoffDate != null ? cutoffDate : today, adminId, clock.instant());
		files.keep(file.fileId());
		return store.find(importId).orElseThrow();
	}

	@Transactional(readOnly = true)
	public Page<ImportRow> list(ReportType type, ImportStatus status, int page, int size) {
		return store.list(type, status, page, size);
	}

	@Transactional(readOnly = true)
	public ImportRow get(UUID importId) {
		return store.find(importId).orElseThrow(ErpImports::notFound);
	}

	/** Primero las de todo el archivo y después por fila. */
	@Transactional(readOnly = true)
	public Page<Issue> issues(UUID importId, IssueSeverity severity, int page, int size) {
		get(importId);
		return store.issues(importId, severity, page, size);
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "import_not_found", "Esa importación no existe",
				"No hay una importación con ese identificador.");
	}

}
