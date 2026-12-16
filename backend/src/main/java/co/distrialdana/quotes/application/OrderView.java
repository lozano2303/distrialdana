package co.distrialdana.quotes.application;

import co.distrialdana.quotes.domain.Order;

/**
 * Un pedido con su cotización, que trae la sucursal, el asesor y los renglones.
 *
 * @param municipalityName el de la otra dirección; null si va a la sucursal
 */
public record OrderView(Order order, QuoteView quote, String municipalityName) {
}
