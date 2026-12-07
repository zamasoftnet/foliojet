package net.zamasoft.foliojet.css.selector;

/**
 * An attribute condition ([attr], [attr=v], [attr~=v], [attr|=v], [attr^=v], [attr$=v], [attr*=v]).
 */
public final class AttributeCondition implements Condition {
	private final ConditionType type;

	private final String localName;

	private final String value;

	public AttributeCondition(ConditionType type, String localName, String value) {
		this.type = type;
		this.localName = localName;
		this.value = value;
	}

	public ConditionType getConditionType() {
		return this.type;
	}

	public String getValue() {
		return this.value;
	}

	public String getLocalName() {
		return this.localName;
	}

	public Specificity getSpecificity() {
		return new Specificity(0, 1, 0);
	}

	/** Case-sensitive CSS substring comparison; an absent attribute or an empty search value never matches. */
	public boolean matchesSubstring(final String attr) {
		if (attr == null || this.value == null || this.value.isEmpty()) {
			return false;
		}
		return switch (this.type) {
		case PREFIX_ATTRIBUTE_CONDITION -> attr.startsWith(this.value);
		case SUFFIX_ATTRIBUTE_CONDITION -> attr.endsWith(this.value);
		case SUBSTRING_ATTRIBUTE_CONDITION -> attr.contains(this.value);
		default -> throw new IllegalStateException("Not a substring attribute condition: " + this.type);
		};
	}

	public String toString() {
		if (this.value == null) {
			return "[" + this.localName + "]";
		}
		final String op;
		switch (this.type) {
		case ONE_OF_ATTRIBUTE_CONDITION:
			op = "~=";
			break;
		case BEGIN_HYPHEN_ATTRIBUTE_CONDITION:
			op = "|=";
			break;
		case PREFIX_ATTRIBUTE_CONDITION:
			op = "^=";
			break;
		case SUFFIX_ATTRIBUTE_CONDITION:
			op = "$=";
			break;
		case SUBSTRING_ATTRIBUTE_CONDITION:
			op = "*=";
			break;
		default:
			op = "=";
			break;
		}
		return "[" + this.localName + op + "\"" + this.value + "\"]";
	}
}
