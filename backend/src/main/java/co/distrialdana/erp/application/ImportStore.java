package co.distrialdana.erp.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.erp.domain.ImportStatus;
import co.distrialdana.erp.domain.Issue;
import co.distrialdana.erp.domain.IssueSeverity;
import co.distrialdana.erp.domain.ReportType;

/** Las importaciones y sus inconsistencias. */
@SecondaryPort
public interface ImportStore {

	record ImportRow(UUID importId, ReportType reportType, String source, ImportStatus status, String fileName,
			LocalDate cutoffDate, UUID fileId, UUID uploadedBy, int rowsRead, int rowsLoaded, int rowsWithErrors,
			int rowsWithWarnings, String failureReason, Instant finishedAt, Instant createdAt) {
	}

	record Page<T>(List<T> items, int page, int size, long total) {

		public Page {
			items = List.copyOf(items);
		}

	}

	UUID create(ReportType type, UUID fileId, String fileName, String sha256, LocalDate cutoffDate, UUID uploadedBy,
			Instant now);

	Optional<ImportRow> find(UUID importId);

	/** La importación anterior del mismo archivo y tipo que no se rechazó. */
	Optional<UUID> sameFile(ReportType type, String sha256);

	Page<ImportRow> list(ReportType type, ImportStatus status, int page, int size);

	Page<Issue> issues(UUID importId, IssueSeverity severity, int page, int size);

	/** Toma la más vieja en espera y la deja en processing. Vacío si no hay. */
	Optional<ImportRow> claimNext(Instant now);

	/** Las que llevan en processing desde antes de ese momento vuelven a received: el worker se cayó. */
	int release(Instant stuckSince);

	void finish(UUID importId, ImportStatus status, int rowsRead, int rowsLoaded, List<Issue> issues, Instant now);

	void fail(UUID importId, ImportStatus status, String reason, Instant now);

}
