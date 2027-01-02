package co.distrialdana.merchandising.domain;

/** Una configuración que no se puede guardar. */
public class SettingsRuleBroken extends RuntimeException {

	private static final long serialVersionUID = 1L;

	/** Qué regla no se cumplió. */
	public enum Rule {

		NOT_A_MONDAY, WEEK_INCOMPLETE, STARTS_TOO_LATE, ENDS_BEFORE_START, TARGET_DOES_NOT_FIT

	}

	private final Rule rule;

	public SettingsRuleBroken(Rule rule) {
		super(rule.name());
		this.rule = rule;
	}

	public Rule rule() {
		return rule;
	}

}
