package co.distrialdana.quotes.domain;

import java.util.UUID;

/** Lo que no alcanzó: de {@code previousBoxes} quedaron {@code boxes}; con cero, el producto sigue como agotado. */
public record Adjustment(UUID presentationId, int previousBoxes, int boxes) {
}
