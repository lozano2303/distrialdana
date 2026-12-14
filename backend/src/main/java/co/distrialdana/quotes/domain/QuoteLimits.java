package co.distrialdana.quotes.domain;

/** Los límites contra el acaparamiento, por cuenta (RNF-CON-05). Cancelaciones al día: por confirmar, Q-071. */
public record QuoteLimits(int maxOpen, int maxCancellationsPerDay) {
}
