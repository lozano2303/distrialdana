package co.distrialdana.erp.domain;

import java.util.List;

/** Lo que sale de leer un reporte: rechazado completo, o traducido con sus inconsistencias por fila. */
public sealed interface Reading {

	/** El archivo no se carga: no cambia nada. El motivo no lleva datos de las filas. */
	record Rejected(String reason) implements Reading {
	}

	/** Las filas buenas y las inconsistencias, en el orden del archivo. */
	record Translated(int rowsRead, List<CustomerRecord> records, List<Issue> issues) implements Reading {

		public Translated {
			records = List.copyOf(records);
			issues = List.copyOf(issues);
		}

	}

}
