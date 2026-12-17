package co.distrialdana.quotes.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Una cotización (HU-QUO-002 y HU-QUO-003). {@code agencyId} es la que atendía la sucursal al enviarla: de ahí están
 * apartadas las cajas, aunque el ERP después la cambie.
 *
 * @param requestedBy la cuenta que la envió
 * @param advisorId el asesor que la tomó; null mientras nadie la toma, igual que {@code takenAt}
 * @param amounts null mientras no tiene precios
 * @param cancelReason null si no está cancelada, igual que {@code cancelledAt}
 * @param returnedAt cuándo el cliente la devolvió a su carrito; null salvo en {@link QuoteStatus#RETURNED_TO_CART}
 * @param deadlines los plazos que corren; {@link Deadlines#NONE} si no corre ninguno
 */
public record Quote(UUID quoteId, String number, QuoteStatus status, UUID customerId, UUID requestedBy, int agencyId,
		Instant requestedAt, UUID advisorId, Instant takenAt, Instant pricedAt, Amounts amounts, String cancelReason,
		Instant cancelledAt, Instant returnedAt, List<QuoteItem> items, long version, Deadlines deadlines) {

	/** Los montos que calculó la plataforma al ponerle precios (12-ux-ui/quote-pricing.md#reglas). */
	public record Amounts(BigDecimal subtotal, BigDecimal tax, BigDecimal total, BigDecimal taxRate) {
	}

	/**
	 * Los plazos en horario laboral (12-ux-ui/quote-deadlines.md). Cada fecha es null cuando no corre: las del asesor
	 * mientras está en revisión, las del cliente mientras está cotizada.
	 *
	 * @param nextReminderAt el próximo recordatorio al asesor: el de 15 minutos y después el de 1 hora
	 * @param remindersSent cuántos recordatorios al asesor salieron: 0, 1 o 2
	 * @param offerReminderAt el recordatorio al cliente, a la hora de cotizada
	 */
	public record Deadlines(Instant nextReminderAt, int remindersSent, Instant reviewExpiresAt,
			Instant offerReminderAt, Instant offerExpiresAt) {

		public static final Deadlines NONE = new Deadlines(null, 0, null, null, null);

	}

	public Quote {
		items = List.copyOf(items);
		deadlines = deadlines == null ? Deadlines.NONE : deadlines;
	}

	public int totalBoxes() {
		return items.stream().mapToInt(QuoteItem::boxes).sum();
	}

	/** El motivo que se le dice al cliente: nunca que la marcaron como posible orden falsa (HU-QUO-014). */
	public String cancelReasonForCustomer() {
		return AdvisorCancelReason.POSSIBLE_FALSE_ORDER.code().equals(cancelReason)
				? AdvisorCancelReason.CUSTOMER_INACTIVE.code() : cancelReason;
	}

	/** Si la tomó esa persona. */
	public boolean isTakenBy(UUID userId) {
		return userId.equals(advisorId);
	}

}
