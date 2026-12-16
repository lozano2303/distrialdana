package co.distrialdana.quotes.domain;

import java.util.Locale;
import java.util.Optional;

/** Cómo paga el cliente el pedido (Q-013, 12-ux-ui/quote-confirm.md#c1-confirmar). */
public enum PaymentMethod {

	/** Paga cuando recibe. */
	CASH_ON_DELIVERY,

	/** Paga en línea por PSE, con la pasarela. */
	BANK_TRANSFER;

	public String code() {
		return name().toLowerCase(Locale.ROOT);
	}

	/** Vacío si el código no es de ninguna. */
	public static Optional<PaymentMethod> of(String code) {
		for (PaymentMethod method : values()) {
			if (method.code().equals(code)) {
				return Optional.of(method);
			}
		}
		return Optional.empty();
	}

}
