package co.distrialdana.quotes.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import co.distrialdana.quotes.domain.Adjustment;
import co.distrialdana.quotes.domain.Branch;
import co.distrialdana.quotes.domain.LineStatus;
import co.distrialdana.quotes.domain.StockLine;
import co.distrialdana.quotes.domain.SubmitBlock;

/** El carrito completo, como lo responde cada ruta. {@code adjustments} viene vacío al consultar. */
public record CartView(Optional<Branch> branch, List<Line> lines, int totalBoxes, Optional<Instant> reservedUntil,
		Instant serverTime, List<NamedAdjustment> adjustments, long version,
		Optional<SubmitBlock> submitBlock, int cancellationsLeftToday) {

	public CartView {
		lines = List.copyOf(lines);
		adjustments = List.copyOf(adjustments);
	}

	/** Una presentación: lo que pidió, cómo está y hasta cuántas cajas puede poner. */
	public record Line(StockLine stock, int boxes, LineStatus status, int maxBoxes) {
	}

	/** Un ajuste con el nombre del producto, para poder contarlo. */
	public record NamedAdjustment(Adjustment adjustment, String productName) {
	}

}
