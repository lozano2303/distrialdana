package co.distrialdana.quotes.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.CancelMotive;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteActivity;
import co.distrialdana.quotes.domain.QuoteStatus;
import co.distrialdana.quotes.domain.StockLine;

/** Las cotizaciones guardadas. Nadie ve la de otra cuenta: todas las lecturas piden el dueño. */
@SecondaryPort
public interface QuoteStore {

	/** Un producto por enviar: cómo está en el catálogo ahora y cuántas cajas. */
	record NewItem(StockLine product, int boxes) {
	}

	/** @param dayStart desde cuándo cuentan las cancelaciones de hoy */
	QuoteActivity activity(UUID userId, Instant dayStart);

	/** La crea en revisión, con el siguiente número del año, y anota el primer estado. */
	Quote create(UUID userId, UUID customerId, int agencyId, List<NewItem> items, int year, Instant now);

	Optional<Quote> find(UUID userId, UUID quoteId);

	/** Bloqueada hasta que termine la transacción: dos cambios a la vez pasan uno después del otro. */
	Optional<Quote> lock(UUID userId, UUID quoteId);

	/** La más nueva primero. {@code status} null: todas. */
	List<Quote> list(UUID userId, QuoteStatus status, int page, int size);

	long count(UUID userId, QuoteStatus status);

	/** El cliente la cancela. {@code motive} null si no quiso decirlo. */
	void cancelByCustomer(UUID quoteId, UUID userId, CancelMotive motive, Instant now);

}
