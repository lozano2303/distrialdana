package co.distrialdana.quotes.domain;

/** Un cambio que el carrito no acepta. El carrito queda como estaba. */
public class CartRuleBroken extends RuntimeException {

	private static final long serialVersionUID = 1L;

	/** Qué regla no se cumplió. */
	public enum Rule {

		BOX_LIMIT, TOO_MANY_PRODUCTS, NOT_IN_CART

	}

	private final Rule rule;

	public CartRuleBroken(Rule rule) {
		super(rule.name());
		this.rule = rule;
	}

	public Rule rule() {
		return rule;
	}

}
