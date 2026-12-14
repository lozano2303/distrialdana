package co.distrialdana.catalog.domain;

import java.util.UUID;

/** Las cajas de una presentación en una agencia: lo que una reserva bloquea y lo que se avisa cuando cambia. */
public record StockItem(int agencyId, UUID presentationId) {
}
