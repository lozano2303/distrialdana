package co.distrialdana.erp.application;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.erp.domain.Sheet;

/** Lee la primera hoja de un Excel (ADR-020). */
@SecondaryPort
public interface SpreadsheetReader {

	/** El archivo no es un Excel que se pueda leer o pasa del tope de filas. */
	final class UnreadableReport extends RuntimeException {

		private static final long serialVersionUID = 1L;

		public UnreadableReport(String message, Throwable cause) {
			super(message, cause);
		}

	}

	Sheet read(byte[] content, int maxRows);

}
