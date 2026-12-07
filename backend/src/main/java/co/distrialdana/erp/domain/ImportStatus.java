package co.distrialdana.erp.domain;

/** received → processing → completed, completed_with_issues, failed o rejected. failed y rejected no cambian nada. */
public enum ImportStatus {

	received, processing, completed, completed_with_issues, failed, rejected;

	/** Cómo termina una importación que se cargó. */
	public static ImportStatus finished(int errors, int warnings) {
		return errors == 0 && warnings == 0 ? completed : completed_with_issues;
	}

	public boolean isFinal() {
		return this != received && this != processing;
	}

}
