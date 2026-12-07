package co.distrialdana.erp.infrastructure;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;

import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.ReadingOptions;
import org.dhatim.fastexcel.reader.Row;
import org.springframework.stereotype.Component;

import co.distrialdana.erp.application.SpreadsheetReader;
import co.distrialdana.erp.domain.Sheet;
import co.distrialdana.erp.domain.SheetRow;

/**
 * Lee la primera hoja con fastexcel-reader, fila por fila (ADR-020). Los números llegan como texto sin ".0" ni notación
 * científica: el ERP guarda algunos códigos como número.
 */
@Component
class FastexcelSpreadsheetReader implements SpreadsheetReader {

	/** Sin formatos; una celda que no se puede interpretar queda vacía en vez de romper la lectura. */
	private static final ReadingOptions OPTIONS = new ReadingOptions(false, true);

	@Override
	public Sheet read(byte[] content, int maxRows) {
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(content), OPTIONS);
				Stream<Row> rows = workbook.getFirstSheet().openStream()) {
			Iterator<Row> iterator = rows.iterator();
			if (!iterator.hasNext()) {
				throw new UnreadableReport("El reporte está vacío: no tiene encabezados.", null);
			}
			List<String> headers = cells(iterator.next());
			List<SheetRow> sheetRows = new ArrayList<>();
			while (iterator.hasNext()) {
				Row row = iterator.next();
				List<String> cells = cells(row);
				if (cells.stream().allMatch(cell -> cell == null)) {
					continue;
				}
				if (sheetRows.size() == maxRows) {
					throw new UnreadableReport("El reporte pasa de " + maxRows + " filas.", null);
				}
				// El número de la fila en el Excel, para que quien lo subió la encuentre
				sheetRows.add(new SheetRow(row.getRowNum(), cells));
			}
			return new Sheet(headers, sheetRows);
		}
		catch (IOException | UncheckedIOException | IllegalStateException | IllegalArgumentException ex) {
			throw new UnreadableReport("El archivo no es un Excel (.xlsx) que se pueda leer.", ex);
		}
	}

	private static List<String> cells(Row row) {
		List<String> cells = new ArrayList<>();
		for (int i = 0; i < row.getCellCount(); i++) {
			cells.add(row.getOptionalCell(i).map(FastexcelSpreadsheetReader::text).orElse(null));
		}
		return cells;
	}

	private static String text(Cell cell) {
		return switch (cell.getType()) {
			case NUMBER -> plain(cell.asNumber());
			case STRING, FORMULA -> cell.getText();
			case BOOLEAN -> cell.asBoolean().toString();
			default -> null;
		};
	}

	private static String plain(BigDecimal number) {
		return number == null ? null : number.stripTrailingZeros().toPlainString();
	}

}
