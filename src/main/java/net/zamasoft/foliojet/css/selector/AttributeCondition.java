package net.zamasoft.foliojet.css.selector;

import java.util.Set;
import java.util.StringTokenizer;

import net.zamasoft.foliojet.xml.vocab.XHTML;

/**
 * An attribute condition ([attr], [attr=v], [attr~=v], [attr|=v], [attr^=v], [attr$=v], [attr*=v]).
 * <p>
 * Case follows Selectors 4 §6 and HTML (2026-12-20, real-site round 98, leonardo-hotels.com): on an HTML element in an
 * HTML document the name ignores ASCII case, and a value does so only for HTML's list of attributes below or with the
 * {@code i} flag ({@code s} keeps case). Names were compared as written, so Angular's
 * {@code [_ngcontent-serverApp-c1]} never met the parser's lowercased attribute and no component rule applied (a
 * clipped carousel printed 36 photos over 17 pages); {@code =} and {@code ~=} ignored case for every attribute.
 * </p>
 */
public final class AttributeCondition implements Condition {
	public enum Case {
		DEFAULT, INSENSITIVE, SENSITIVE
	}

	// HTML, "Case-sensitivity of selectors". Even on HTML elements, other values are case-sensitive.
	private static final Set<String> HTML_INSENSITIVE = Set.of(
			"accept", "accept-charset", "align", "alink", "axis", "bgcolor", "charset", "checked", "clear",
			"codetype", "color", "compact", "declare", "defer", "dir", "direction", "disabled", "enctype",
			"face", "frame", "hreflang", "http-equiv", "lang", "language", "link", "media", "method", "multiple",
			"nohref", "noresize", "noshade", "nowrap", "readonly", "rel", "rev", "rules", "scope", "scrolling",
			"selected", "shape", "target", "text", "type", "valign", "valuetype", "vlink");

	private final ConditionType type;
	private final String localName;
	private final String htmlName;
	private final String value;
	private final Case flag;
	private final String foldedValue;

	public AttributeCondition(ConditionType type, String localName, String value) {
		this(type, localName, value, Case.DEFAULT);
	}

	public AttributeCondition(ConditionType type, String localName, String value, Case flag) {
		this.type = type;
		this.localName = localName;
		this.htmlName = XHTML.asciiLowerCase(localName);
		this.value = value;
		this.flag = flag;
		this.foldedValue = value != null && (flag == Case.INSENSITIVE
				|| flag == Case.DEFAULT && HTML_INSENSITIVE.contains(this.htmlName)) ? XHTML.asciiLowerCase(value) : null;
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

	public String getLocalName(boolean htmlElement) {
		return htmlElement ? this.htmlName : this.localName;
	}

	/** A null attribute is absent. Only an explicit i flag folds values outside HTML. */
	public boolean matches(String attr, boolean htmlElement) {
		if (attr == null) {
			return false;
		}
		if (this.value == null) {
			return true;
		}
		final boolean fold = this.foldedValue != null && (htmlElement || this.flag == Case.INSENSITIVE);
		final String expected = fold ? this.foldedValue : this.value;
		final String actual = fold ? XHTML.asciiLowerCase(attr) : attr;
		return switch (this.type) {
		case ATTRIBUTE_CONDITION -> actual.equals(expected);
		case ONE_OF_ATTRIBUTE_CONDITION -> containsWord(actual, expected);
		case BEGIN_HYPHEN_ATTRIBUTE_CONDITION -> actual.startsWith(expected)
				&& (actual.length() == expected.length() || actual.charAt(expected.length()) == '-');
		case PREFIX_ATTRIBUTE_CONDITION -> !expected.isEmpty() && actual.startsWith(expected);
		case SUFFIX_ATTRIBUTE_CONDITION -> !expected.isEmpty() && actual.endsWith(expected);
		case SUBSTRING_ATTRIBUTE_CONDITION -> !expected.isEmpty() && actual.contains(expected);
		default -> throw new IllegalStateException("Not an attribute condition: " + this.type);
		};
	}

	private static boolean containsWord(String actual, String expected) {
		final StringTokenizer words = new StringTokenizer(actual, XHTML.ASCII_WHITESPACE);
		while (words.hasMoreTokens()) {
			if (words.nextToken().equals(expected)) {
				return true;
			}
		}
		return false;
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
		final String suffix = switch (this.flag) {
		case DEFAULT -> "";
		case INSENSITIVE -> " i";
		case SENSITIVE -> " s";
		};
		return "[" + this.localName + op + "\"" + this.value + "\"" + suffix + "]";
	}
}
