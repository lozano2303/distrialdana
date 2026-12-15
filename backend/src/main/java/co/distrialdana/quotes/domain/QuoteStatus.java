package co.distrialdana.quotes.domain;

/** En qué va una cotización (02-domain/entities-and-rules.md). Pedido, cancelada y devuelta no vuelven a cambiar. */
public enum QuoteStatus {

	IN_REVIEW, PRICED, ORDERED, CANCELLED, RETURNED_TO_CART;

	/** Abierta: tiene cajas apartadas y cuenta para el máximo por cuenta. */
	public boolean isOpen() {
		return this == IN_REVIEW || this == PRICED;
	}

}
