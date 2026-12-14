package co.distrialdana.quotes.domain;

/** Por qué una cuenta no puede enviar otra solicitud ahora, aunque su carrito esté bien. */
public enum SubmitBlock {

	OPEN_QUOTES_LIMIT, DAILY_CANCELLATIONS_LIMIT

}
