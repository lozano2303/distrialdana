package co.distrialdana.erp.domain;

/**
 * Una inconsistencia de la importación. El detalle dice qué pasó sin copiar los datos de la fila: pueden ser datos
 * personales.
 */
public record Issue(Integer rowNumber, IssueSeverity severity, String field, String detail) {

	public static Issue error(int rowNumber, String field, String detail) {
		return new Issue(rowNumber, IssueSeverity.error, field, detail);
	}

	public static Issue warning(Integer rowNumber, String field, String detail) {
		return new Issue(rowNumber, IssueSeverity.warning, field, detail);
	}

}
