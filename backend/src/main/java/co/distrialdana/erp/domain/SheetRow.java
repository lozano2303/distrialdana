package co.distrialdana.erp.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Una fila con su número en el archivo (la de encabezados es la 1). Las celdas vacías llegan como null. */
public record SheetRow(int number, List<String> cells) {

	public SheetRow {
		cells = Collections.unmodifiableList(new ArrayList<>(cells));
	}

	/** La celda de esa columna, o null si la fila es más corta. */
	public String cell(int column) {
		return column < cells.size() ? cells.get(column) : null;
	}

}
