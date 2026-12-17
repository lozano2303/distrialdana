package co.distrialdana.quotes.domain;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Un mensaje del chat de la cotización (HU-QUO-008). No se edita ni se borra.
 *
 * @param senderId quien lo escribió; null en los del sistema
 * @param quickAction {@code ask} si es una pregunta lista del cliente; si no, null
 * @param readAt cuándo lo leyó la otra persona; null sin leer y en los del sistema
 */
public record ChatMessage(UUID messageId, UUID quoteId, Sender sender, UUID senderId, String body, String quickAction,
		Instant readAt, Instant createdAt) {

	/** Quién lo escribió. */
	public enum Sender {

		CUSTOMER, ADVISOR, SYSTEM;

		public String code() {
			return name().toLowerCase(Locale.ROOT);
		}

		/** La otra persona de la conversación. */
		public Sender other() {
			return this == CUSTOMER ? ADVISOR : CUSTOMER;
		}

	}

}
