package co.distrialdana.quotes.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jmolecules.architecture.hexagonal.SecondaryPort;

import co.distrialdana.quotes.domain.AdvisorCancelReason;
import co.distrialdana.quotes.domain.CancelMotive;
import co.distrialdana.quotes.domain.Quote;
import co.distrialdana.quotes.domain.QuoteActivity;
import co.distrialdana.quotes.domain.QuotePricing.Priced;
import co.distrialdana.quotes.domain.QuoteStatus;
import co.distrialdana.quotes.domain.StockLine;

/**
 * Las cotizaciones guardadas. Las lecturas del cliente piden el dueño: nadie ve la de otra cuenta. Las del personal no,
 * y quien llama revisa la agencia.
 */
@SecondaryPort
public interface QuoteStore {

	/** Un producto por enviar: cómo está en el catálogo ahora y cuántas cajas. */
	record NewItem(StockLine product, int boxes) {
	}

	/** Los plazos que el worker revisa, cada uno con su columna. */
	enum Due {

		REVIEW_EXPIRY, OFFER_EXPIRY, REVIEW_REMINDER, OFFER_REMINDER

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

	/** Se volvió pedido: la deja en ordered y lo anota. */
	void markOrdered(UUID quoteId, UUID userId, Instant now);

	/** Le sube la versión, para que quien la mira vuelva a pedirla: cambió su pedido. */
	void touch(UUID quoteId, Instant now);

	/** El cliente la cancela. {@code motive} null si no quiso decirlo. */
	void cancelByCustomer(UUID quoteId, UUID userId, CancelMotive motive, Instant now);

	/** La cancela el asesor que la tomó, sin plazos (HU-QUO-014). */
	void cancelByAdvisor(UUID quoteId, UUID advisorId, AdvisorCancelReason reason, Instant now);

	/** Queda devuelta al carrito, sin plazos (HU-QUO-005). */
	void returnToCart(UUID quoteId, UUID userId, Instant now);

	// ------------------------------------------------------------------ el personal

	/** Sin revisar el dueño. */
	Optional<Quote> findAny(UUID quoteId);

	/** Bloqueada, sin revisar el dueño. */
	Optional<Quote> lockAny(UUID quoteId);

	/** En revisión y sin tomar, la más vieja primero. {@code agencyId} null: de todas las agencias. */
	List<Quote> pending(Integer agencyId, int page, int size);

	long countPending(Integer agencyId);

	/** Las que tomó: primero las que le falta cotizar, después las cotizadas y al final las terminadas. */
	List<Quote> takenBy(UUID advisorId, int page, int size);

	long countTakenBy(UUID advisorId);

	/**
	 * La toma si sigue en revisión, sin asesor y, con {@code agencyId}, es de esa agencia. Así de dos a la vez solo
	 * gana uno.
	 * @return si la tomó
	 */
	boolean take(UUID quoteId, UUID advisorId, Integer agencyId, Instant now);

	/** La deja sin asesor otra vez y lo anota en el historial. */
	void release(UUID quoteId, UUID advisorId, Instant now);

	/** Guarda los precios y los montos, la deja cotizada y lo anota. */
	void price(UUID quoteId, UUID advisorId, Priced priced, Instant now);

	// ------------------------------------------------------------------ los plazos

	/** Arranca los del asesor: el primer recordatorio y el vencimiento. */
	void startReview(UUID quoteId, Instant reminderAt, Instant expiresAt);

	/** Detiene los del asesor y arranca los del cliente. */
	void startOffer(UUID quoteId, Instant reminderAt, Instant expiresAt);

	/** Bloquea una abierta sin plazos, de las de antes del despliegue. Las que otro bloqueó se saltan. */
	Optional<Quote> lockWithoutDeadlines();

	/** Bloquea una a la que ya le llegó ese plazo. Las que otro bloqueó se saltan. */
	Optional<Quote> lockDue(Due due, Instant now);

	/** Anota el recordatorio al asesor. {@code nextReminderAt} null si ya no queda otro. */
	void reminded(UUID quoteId, Instant nextReminderAt);

	/** Anota el recordatorio al cliente. */
	void offerReminded(UUID quoteId);

	/** La cancela por tiempo: sin quién la canceló, con su motivo y sin plazos. */
	void expire(UUID quoteId, String reason, String note, Instant now);

	/** Le quita los plazos que le queden. */
	void stopDeadlines(UUID quoteId);

}
