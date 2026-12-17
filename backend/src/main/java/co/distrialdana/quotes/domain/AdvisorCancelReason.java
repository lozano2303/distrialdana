package co.distrialdana.quotes.domain;

import java.util.Locale;

/** Por qué la canceló el asesor (HU-QUO-014). El segundo suma una incidencia al cliente. */
public enum AdvisorCancelReason {

	CUSTOMER_INACTIVE, POSSIBLE_FALSE_ORDER;

	public String code() {
		return name().toLowerCase(Locale.ROOT);
	}

}
