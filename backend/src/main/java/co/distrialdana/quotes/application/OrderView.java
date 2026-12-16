package co.distrialdana.quotes.application;

import co.distrialdana.quotes.domain.Order;
import co.distrialdana.quotes.domain.Payment;

/**
 * Un pedido con su cotización, que trae la sucursal, el asesor y los renglones.
 *
 * @param municipalityName el de la otra dirección; null si va a la sucursal
 * @param lastAttempt el intento de pago más reciente; null si no hay
 * @param paid el intento aprobado; null si no está pagado
 */
public record OrderView(Order order, QuoteView quote, String municipalityName, Payment lastAttempt, Payment paid) {
}
