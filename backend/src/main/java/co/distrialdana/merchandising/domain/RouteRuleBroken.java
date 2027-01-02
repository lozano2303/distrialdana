package co.distrialdana.merchandising.domain;

/** Una ruta que no se puede guardar. La que estaba guardada queda igual. */
public class RouteRuleBroken extends RuntimeException {

	private static final long serialVersionUID = 1L;

	/** Qué regla no se cumplió. */
	public enum Rule {

		POSITIONS, TWO_LUNCHES, DAY_TOO_LONG

	}

	private final Rule rule;

	public RouteRuleBroken(Rule rule) {
		super(rule.name());
		this.rule = rule;
	}

	public Rule rule() {
		return rule;
	}

}
