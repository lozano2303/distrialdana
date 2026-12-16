package co.distrialdana.quotes.domain;

import java.util.Locale;
import java.util.Optional;

/** Cómo va un intento de pago en la pasarela (payment_status_enum en 07-quotes.dbml). */
public enum PaymentStatus {

	PENDING, APPROVED,

	/** El banco lo rechazó. */
	DECLINED,

	/** Error técnico de la pasarela; no se cobró. */
	FAILED,

	/** El cliente lo abandonó o se canceló para abrir otro intento. */
	CANCELLED, REFUNDED;

	public String code() {
		return name().toLowerCase(Locale.ROOT);
	}

	/** El estado que dice la pasarela. Procesando sigue siendo pendiente aquí; vacío si no lo conoce. */
	public static Optional<PaymentStatus> fromGateway(String status) {
		if ("PROCESSING".equals(status)) {
			return Optional.of(PENDING);
		}
		for (PaymentStatus value : values()) {
			if (value.name().equals(status)) {
				return Optional.of(value);
			}
		}
		return Optional.empty();
	}

}
