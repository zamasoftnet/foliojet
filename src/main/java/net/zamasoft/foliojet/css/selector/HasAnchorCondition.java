package net.zamasoft.foliojet.css.selector;

/**
 * The subject of a relative selector in {@code :has()} that starts with a combinator, such as {@code :has(> img)} or
 * {@code :has(+ .next)} (2026-11-30, real-site test §22). The argument is read as this condition, the combinator and
 * the rest; matching the whole against an element offers this condition every element the combinator leads to, and
 * those are the subjects that {@code :has()} holds for. Without it the argument was refused, and with it the whole
 * rule, other selectors of its list included (MathWorld's print rules).
 */
public final class HasAnchorCondition implements Condition {
	public static final HasAnchorCondition INSTANCE = new HasAnchorCondition();

	private HasAnchorCondition() {
	}

	public ConditionType getConditionType() {
		return ConditionType.HAS_ANCHOR_CONDITION;
	}

	public String getValue() {
		return null;
	}

	public String getLocalName() {
		return null;
	}

	/** The subject adds nothing: a relative selector has the specificity of its other compounds. */
	public Specificity getSpecificity() {
		return new Specificity(0, 0, 0);
	}

	public String toString() {
		return ":has-subject";
	}
}
