package net.zamasoft.foliojet.css;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.w3c.dom.Document;

import com.helger.css.decl.CSSSelector;
import com.helger.css.decl.CSSSelectorAttribute;
import com.helger.css.decl.CSSSelectorSimpleMember;
import com.helger.css.decl.CSSStyleRule;
import com.helger.css.decl.ECSSSelectorCombinator;
import com.helger.css.decl.ICSSSelectorMember;
import com.helger.css.writer.CSSWriterSettings;

import net.zamasoft.foliojet.css.parser.SelectorConverter;
import net.zamasoft.foliojet.css.selector.AttributeCondition;

/**
 * The selectors of the page's SVG paint rules that start in the HTML around an inline SVG (2026-12-22, measured round
 * 115 of COPPER 4, popularfx.com: Pagelayer fills its section dividers with
 * {@code .p-qkz7847 .pagelayer-svg-top .pagelayer-shape-fill{fill:#ffffff}}, .p-qkz7847 an HTML element above the svg,
 * and the white waves were drawn black). Batik sees only the SVG document, where no element is .p-qkz7847. A selector
 * whose leading compounds match the HTML ancestors of the svg gets the rest added: under an {@code .a},
 * {@code .a .b .c} adds {@code .b .c}. After a child combinator the rest is added only when it starts at a plain
 * {@code svg}, or {@code *} before a descendant combinator: the root, which needs no marker ({@code .a > svg rect} adds
 * {@code svg rect}, {@code .a > svg > .c} adds {@code svg > .c}). A rest of one compound does not take the root
 * ({@code .a .b} adds {@code * .b}, {@code .a > svg} nothing): the host cascade styles the svg element itself. Each rest
 * is its selector without the HTML part (codex reviews 2 to 8: a marker attribute for the root raised the specificity
 * of some rests and not others, and checking the document for other roots stopped rules unevenly). Known limits: rules
 * that lose different HTML parts compare without them (an id lost against classes lost); {@code svg > .c} also takes
 * the children of an svg nested in the root; a rest after a child combinator that starts at a class of the root is not
 * added.
 */
final class SVGHostSelectors {
	private static final CSSWriterSettings WRITER = new CSSWriterSettings();

	/** The HTML elements around the svg, its parent first. */
	private final List<CSSElement> ancestors;

	private SVGHostSelectors(final List<CSSElement> ancestors) {
		this.ancestors = ancestors;
	}

	/**
	 * @param host the style of the svg element
	 * @return null when the svg has no HTML element around it
	 */
	static SVGHostSelectors of(final CSSStyle host, final Document document) {
		if (host == null || document == null || document.getDocumentElement() == null) {
			return null;
		}
		final List<CSSElement> ancestors = new ArrayList<CSSElement>();
		for (CSSStyle style = host.getParentStyle(); style != null; style = style.getParentStyle()) {
			final CSSElement e = style.getCSSElement();
			// anonymous boxes and pseudo-elements have no attributes
			if (e != null && e.lName != null && e.atts != null) {
				ancestors.add(e);
			}
		}
		return ancestors.isEmpty() ? null : new SVGHostSelectors(ancestors);
	}

	/**
	 * A complex selector of a rule: its compounds, the combinator before each (null before the first) and the text of
	 * each compound.
	 */
	record Complex(List<List<ICSSSelectorMember>> compounds, List<ECSSSelectorCombinator> combinators,
			List<String> texts) {
	}

	/** The complex selectors of a rule's selector list that have a combinator (parsed once per rule). */
	static List<Complex> split(final String text) {
		final List<Complex> out = new ArrayList<Complex>();
		if (text.indexOf(' ') < 0 && text.indexOf('>') < 0) {
			return out;
		}
		final CSSStyleRule rule = SVGAttributeSelectors.parse(text);
		if (rule == null) {
			return out;
		}
		for (final CSSSelector selector : rule.getAllSelectors()) {
			final List<List<ICSSSelectorMember>> compounds = new ArrayList<List<ICSSSelectorMember>>();
			final List<ECSSSelectorCombinator> combinators = new ArrayList<ECSSSelectorCombinator>();
			final List<String> texts = new ArrayList<String>();
			List<ICSSSelectorMember> compound = new ArrayList<ICSSSelectorMember>();
			StringBuilder compoundText = new StringBuilder();
			ECSSSelectorCombinator before = null;
			for (final ICSSSelectorMember member : selector.getAllMembers()) {
				if (member instanceof ECSSSelectorCombinator combinator) {
					compounds.add(compound);
					combinators.add(before);
					texts.add(compoundText.toString());
					compound = new ArrayList<ICSSSelectorMember>();
					compoundText = new StringBuilder();
					before = combinator;
				} else {
					compound.add(member);
					compoundText.append(member.getAsCSSString(WRITER, 0));
				}
			}
			compounds.add(compound);
			combinators.add(before);
			texts.add(compoundText.toString());
			if (compounds.size() > 1) {
				out.add(new Complex(compounds, combinators, texts));
			}
		}
		return out;
	}

	/** The selector list with the rests that start inside the svg added ({@code split} is {@link #split(String)}). */
	String expand(final String text, final List<Complex> split) {
		final Set<String> added = new LinkedHashSet<String>();
		for (final Complex selector : split) {
			final List<List<ICSSSelectorMember>> compounds = selector.compounds();
			final List<ECSSSelectorCombinator> combinators = selector.combinators();
			for (int k = 1; k < compounds.size(); ++k) {
				final boolean last = k == compounds.size() - 1;
				final boolean child = combinators.get(k) == ECSSSelectorCombinator.GREATER;
				if (child ? last || !root(compounds.get(k), combinators.get(k + 1))
						: combinators.get(k) != ECSSSelectorCombinator.BLANK) {
					continue;
				}
				if (!this.matchesAncestors(compounds, combinators, k - 1, child)) {
					continue;
				}
				// a rest of one compound would take the root, which the host cascade styles
				final StringBuilder rest = new StringBuilder(last ? "* " : "");
				for (int i = k; i < compounds.size(); ++i) {
					if (i > k) {
						// sibling combinators do not pass SVGAttributeSelectors.accepts
						rest.append(combinators.get(i) == ECSSSelectorCombinator.GREATER ? " > " : " ");
					}
					rest.append(selector.texts().get(i));
				}
				added.add(rest.toString());
			}
		}
		if (added.isEmpty()) {
			return text;
		}
		return text + "," + String.join(",", added);
	}

	/** Whether a compound after a child combinator is the root: {@code svg} alone, or {@code *} before a descendant. */
	private static boolean root(final List<ICSSSelectorMember> compound, final ECSSSelectorCombinator next) {
		if (compound.size() != 1 || !(compound.get(0) instanceof CSSSelectorSimpleMember simple)) {
			return false;
		}
		return simple.getValue().equalsIgnoreCase("svg")
				|| simple.getValue().equals("*") && next == ECSSSelectorCombinator.BLANK;
	}

	/**
	 * Whether compounds 0 to {@code last} match the ancestors, compound {@code last} on the svg's parent when
	 * {@code parent}, on any ancestor otherwise.
	 */
	private boolean matchesAncestors(final List<List<ICSSSelectorMember>> compounds,
			final List<ECSSSelectorCombinator> combinators, final int last, final boolean parent) {
		// matched[i][j]: compounds 0..i match with compound i on ancestor j (0 unknown, 1 yes, 2 no)
		final byte[][] matched = new byte[last + 1][this.ancestors.size()];
		for (int j = 0; j < (parent ? 1 : this.ancestors.size()); ++j) {
			if (this.matchFrom(compounds, combinators, last, j, matched)) {
				return true;
			}
		}
		return false;
	}

	private boolean matchFrom(final List<List<ICSSSelectorMember>> compounds,
			final List<ECSSSelectorCombinator> combinators, final int i, final int j, final byte[][] matched) {
		if (j >= this.ancestors.size()) {
			return false;
		}
		if (matched[i][j] != 0) {
			return matched[i][j] == 1;
		}
		boolean result = false;
		if (matches(compounds.get(i), this.ancestors.get(j))) {
			if (i == 0) {
				result = true;
			} else if (combinators.get(i) == ECSSSelectorCombinator.GREATER) {
				result = this.matchFrom(compounds, combinators, i - 1, j + 1, matched);
			} else if (combinators.get(i) == ECSSSelectorCombinator.BLANK) {
				for (int a = j + 1; a < this.ancestors.size() && !result; ++a) {
					result = this.matchFrom(compounds, combinators, i - 1, a, matched);
				}
			}
			// sibling combinators: the siblings of the ancestors are not known here
		}
		matched[i][j] = result ? (byte) 1 : (byte) 2;
		return result;
	}

	private static boolean matches(final List<ICSSSelectorMember> compound, final CSSElement e) {
		for (final ICSSSelectorMember member : compound) {
			if (member instanceof CSSSelectorSimpleMember simple) {
				final String value = simple.getValue();
				if (simple.isHash()) {
					if (!e.isId(value.substring(1))) {
						return false;
					}
				} else if (simple.isClass()) {
					if (!e.isStyleClass(value.substring(1))) {
						return false;
					}
				} else if (simple.isPseudo()) {
					return false;
				} else if (!value.equals("*") && !value.equalsIgnoreCase(e.lName)) {
					return false;
				}
			} else if (member instanceof CSSSelectorAttribute attr) {
				final AttributeCondition condition = SelectorConverter.convertAttribute(attr);
				// HTML attribute names are case-insensitive (codex review)
				final String name = condition.getLocalName().toLowerCase(Locale.ROOT);
				String value = e.atts.getValue(name);
				if (value == null) {
					value = e.atts.getValue("", name);
				}
				if (!condition.matches(value, true)) {
					return false;
				}
			} else {
				return false;
			}
		}
		return true;
	}
}
