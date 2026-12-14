package co.distrialdana.quotes.domain;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Lo que la cuenta tiene en cotizaciones hoy.
 *
 * @param cancelledToday las que canceló el cliente; las de la plataforma y el asesor no cuentan
 * @param openBoxes las cajas de cada presentación en sus cotizaciones abiertas
 */
public record QuoteActivity(int open, int cancelledToday, Map<UUID, Integer> openBoxes) {

	public QuoteActivity {
		openBoxes = Map.copyOf(openBoxes);
	}

	public Optional<SubmitBlock> block(QuoteLimits limits) {
		if (open >= limits.maxOpen()) {
			return Optional.of(SubmitBlock.OPEN_QUOTES_LIMIT);
		}
		return cancellationsLeft(limits) == 0 ? Optional.of(SubmitBlock.DAILY_CANCELLATIONS_LIMIT) : Optional.empty();
	}

	public int cancellationsLeft(QuoteLimits limits) {
		return Math.max(0, limits.maxCancellationsPerDay() - cancelledToday);
	}

	public int boxesOf(UUID presentationId) {
		return openBoxes.getOrDefault(presentationId, 0);
	}

}
