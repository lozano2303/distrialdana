package co.distrialdana.erp.domain;

import java.util.List;

/** La primera hoja de un reporte: los encabezados y las filas, con cada celda como texto. */
public record Sheet(List<String> headers, List<SheetRow> rows) {

	public Sheet {
		headers = List.copyOf(headers);
		rows = List.copyOf(rows);
	}

}
