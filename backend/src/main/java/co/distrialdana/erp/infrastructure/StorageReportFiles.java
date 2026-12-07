package co.distrialdana.erp.infrastructure;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import co.distrialdana.erp.application.ReportFiles;
import co.distrialdana.storage.StoredFiles;

/** Los reportes en storage, con la categoría erp_report (02-storage.dbml). */
@Component
class StorageReportFiles implements ReportFiles {

	private static final String CATEGORY = "erp_report";

	private final StoredFiles files;

	StorageReportFiles(StoredFiles files) {
		this.files = files;
	}

	@Override
	public Optional<ReportFile> find(UUID fileId) {
		return files.owned(fileId, CATEGORY)
			.map(file -> new ReportFile(file.fileId(), file.originalName(), file.contentHash(), file.attached()));
	}

	@Override
	public void keep(UUID fileId) {
		files.attach(fileId, CATEGORY);
	}

	@Override
	public byte[] content(UUID fileId) {
		return files.content(fileId);
	}

}
