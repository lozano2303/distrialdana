package co.distrialdana.erp.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import co.distrialdana.erp.ErpImportCompleted;
import co.distrialdana.erp.ErpImportFailed;
import co.distrialdana.erp.application.ImportStore.ImportRow;
import co.distrialdana.erp.application.SpreadsheetReader.UnreadableReport;
import co.distrialdana.erp.domain.CustomersMaster;
import co.distrialdana.erp.domain.CustomersMaster.Lookups;
import co.distrialdana.erp.domain.ImportStatus;
import co.distrialdana.erp.domain.Issue;
import co.distrialdana.erp.domain.IssueSeverity;
import co.distrialdana.erp.domain.Reading;
import co.distrialdana.erp.domain.Reading.Rejected;
import co.distrialdana.erp.domain.Reading.Translated;
import co.distrialdana.erp.domain.Sheet;

/**
 * El worker procesa las importaciones en espera, una por vez y la más vieja primero. Todo se carga en una sola
 * transacción: si algo falla a mitad, la importación queda en failed y no cambia nada (HU-ERP-001).
 */
@Service
@PrimaryPort
public class ImportProcessing {

	private static final Logger log = LoggerFactory.getLogger(ImportProcessing.class);

	/** Tope de filas de un reporte (06-data/erp-reports.md). */
	static final int MAX_ROWS = 50_000;

	/** Una importación en processing por más de esto quedó huérfana: el worker se cayó. */
	static final Duration STUCK_AFTER = Duration.ofMinutes(30);

	private final ImportStore store;

	private final ReportFiles files;

	private final SpreadsheetReader reader;

	private final PlaceDirectory places;

	private final CustomerTarget customers;

	private final ApplicationEventPublisher events;

	private final TransactionTemplate tx;

	private final Clock clock;

	ImportProcessing(ImportStore store, ReportFiles files, SpreadsheetReader reader, PlaceDirectory places,
			CustomerTarget customers, ApplicationEventPublisher events, TransactionTemplate tx, Clock clock) {
		this.store = store;
		this.files = files;
		this.reader = reader;
		this.places = places;
		this.customers = customers;
		this.events = events;
		this.tx = tx;
		this.clock = clock;
	}

	/** Procesa la siguiente en espera. false si no había ninguna. */
	public boolean runNext() {
		tx.executeWithoutResult(status -> store.release(clock.instant().minus(STUCK_AFTER)));
		Optional<ImportRow> claimed = tx.execute(status -> store.claimNext(clock.instant()));
		if (claimed == null || claimed.isEmpty()) {
			return false;
		}
		ImportRow row = claimed.get();
		try {
			tx.executeWithoutResult(status -> process(row));
		}
		catch (RuntimeException ex) {
			log.error("La importación {} falló a mitad y no cambió nada", row.importId(), ex);
			tx.executeWithoutResult(status -> end(row, ImportStatus.failed,
					"Falló a mitad de la carga y no se cambió nada. Vuelve a subir el reporte; si se repite, avísale a desarrollo."));
		}
		return true;
	}

	private void process(ImportRow row) {
		Sheet sheet;
		try {
			sheet = reader.read(files.content(row.fileId()), MAX_ROWS);
		}
		catch (UnreadableReport ex) {
			end(row, ImportStatus.rejected, ex.getMessage());
			return;
		}
		Lookups lookups = new Lookups(places.agencies(CustomersMaster.agencyNames(sheet)),
				places.municipalities(CustomersMaster.places(sheet)));
		Reading reading = CustomersMaster.read(sheet, lookups);
		if (reading instanceof Rejected rejected) {
			end(row, ImportStatus.rejected, rejected.reason());
			return;
		}
		Translated translated = (Translated) reading;
		Instant now = clock.instant();
		List<Issue> issues = new ArrayList<>(customers.load(translated.records(), now));
		issues.addAll(translated.issues());
		int errors = (int) issues.stream().filter(issue -> issue.severity() == IssueSeverity.error).count();
		ImportStatus status = ImportStatus.finished(errors, issues.size() - errors);
		store.finish(row.importId(), status, translated.rowsRead(), translated.records().size(), issues, now);
		events.publishEvent(ErpImportCompleted.of(row.importId(), row.reportType().name(), row.cutoffDate(),
				status == ImportStatus.completed_with_issues));
	}

	/** Rechazada o fallida: no cambia nada y se le avisa a quien la subió. */
	private void end(ImportRow row, ImportStatus status, String reason) {
		store.fail(row.importId(), status, reason, clock.instant());
		events.publishEvent(ErpImportFailed.of(row.importId(), row.reportType().name(), row.uploadedBy(),
				row.fileName(), reason));
	}

}
