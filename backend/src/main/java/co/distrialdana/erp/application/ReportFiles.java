package co.distrialdana.erp.application;

import java.util.Optional;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** Los reportes subidos a storage con la categoría erp_report. */
@SecondaryPort
public interface ReportFiles {

	/** Un reporte que se puede importar: existe, es de la categoría y todavía tiene contenido. */
	record ReportFile(UUID fileId, String name, String sha256, boolean alreadyUsed) {
	}

	Optional<ReportFile> find(UUID fileId);

	/** Confirma que el archivo se usa, para que la limpieza no lo borre. */
	void keep(UUID fileId);

	byte[] content(UUID fileId);

}
