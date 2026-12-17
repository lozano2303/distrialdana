package co.distrialdana.quotes.domain;

/** Lo que le pasó a una cotización, para quien la está mirando (12-ux-ui/quote-pricing.md#en-vivo). */
public enum QuoteChange {

	REQUESTED, TAKEN, RELEASED, PRICED, CANCELLED, RETURNED_TO_CART, ORDERED, DELIVERY_CONFIRMED, PAYMENT_CHANGED

}
