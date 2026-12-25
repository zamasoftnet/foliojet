package net.zamasoft.foliojet.css;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.w3c.dom.Document;

import com.helger.css.decl.CSSSelector;
import com.helger.css.decl.CSSSelectorAttribute;
import com.helger.css.decl.CSSSelectorMemberNot;
import com.helger.css.decl.CSSSelectorMemberPseudoIs;
import com.helger.css.decl.CSSSelectorMemberPseudoWhere;
import com.helger.css.decl.CSSSelectorSimpleMember;
import com.helger.css.decl.CSSStyleRule;
import com.helger.css.decl.ECSSSelectorCombinator;
import com.helger.css.decl.ICSSSelectorMember;
import com.helger.css.writer.CSSWriterSettings;

import net.zamasoft.foliojet.css.parser.SelectorConverter;
import net.zamasoft.foliojet.css.selector.AttributeCondition;
import net.zamasoft.foliojet.css.token.Tokens;

/**
 * The selectors of the page's SVG paint rules that start in the HTML around an inline SVG (2026-12-22, measured round
 * 115 of COPPER 4, popularfx.com: Pagelayer fills its section dividers with
 * {@code .p-qkz7847 .pagelayer-svg-top .pagelayer-shape-fill{fill:#ffffff}}, .p-qkz7847 an HTML element above the svg,
 * and the white waves were drawn black). Batik sees only the SVG document, where no element is .p-qkz7847. A selector
 * whose leading compounds match the HTML ancestors of the svg gets the rest added: under an {@code .a},
 * {@code .a .b .c} adds {@code .b .c}. After a child combinator the rest is added only when it starts at an
 * {@code svg}, or {@code *} before a descendant combinator: the root, which needs no marker ({@code .a > svg rect} adds
 * {@code svg rect}, {@code .a > svg > .c} adds {@code svg > .c}). A rest of one compound does not take the root
 * ({@code .a .b} adds {@code * .b}, {@code .a > svg} nothing): the host cascade styles the svg element itself. Each rest
 * is its selector without the HTML part (codex reviews 2 to 8: a marker attribute for the root raised the specificity
 * of some rests and not others, and checking the document for other roots stopped rules unevenly), and one attribute
 * test every element passes ({@link #LOST}) for each class the HTML part had, {@link #ID} of them for an id, so that two
 * rests compare as their rules do (2026-12-25, measured round 124 of COPPER 4: care.org's logo, orange by
 * {@code .header:not(.header__home) .logo svg *} before {@code .header .logo svg *} for the white one, was drawn white on
 * white). Known limits: {@code svg > .c} also takes the children of an svg nested in the root; a rest after a child
 * combinator that starts at a class of the root is not added.
 */
final class SVGHostSelectors {
	private static final CSSWriterSettings WRITER = new CSSWriterSettings();

	/** The name of an attribute test that every element of the SVG passes ({@link SVGAttributeSelectors}). */
	static final String LOST = "data-copper-html-part";

	/** How many classes an id of the HTML part counts as. */
	private static final int ID = 24;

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
				int lost = 0;
				for (int i = 0; i < k; ++i) {
					lost += specificity(compounds.get(i));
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
				added.add(rest.append(("[" + LOST + "]").repeat(Math.min(lost, 4 * ID))).toString());
			}
		}
		if (added.isEmpty()) {
			return text;
		}
		return text + "," + String.join(",", added);
	}

	/** Whether a compound after a child combinator is the root: of type svg, or {@code *} before a descendant. */
	private static boolean root(final List<ICSSSelectorMember> compound, final ECSSSelectorCombinator next) {
		if (compound.isEmpty() || !(compound.get(0) instanceof CSSSelectorSimpleMember simple)) {
			return false;
		}
		return simple.getValue().equalsIgnoreCase("svg")
				|| compound.size() == 1 && simple.getValue().equals("*") && next == ECSSSelectorCombinator.BLANK;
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
		if (matches(compounds.get(i), subject(this.ancestors.get(j)))) {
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

	/** An element compounds are tested against: one of the HTML around the svg, or one in it. */
	interface Subject {
		boolean isType(String name);

		boolean isId(String id);

		boolean isStyleClass(String name);

		boolean matches(AttributeCondition condition);
	}

	private static Subject subject(final CSSElement e) {
		return new Subject() {
			@Override
			public boolean isType(final String name) {
				return name.equalsIgnoreCase(e.lName);
			}

			@Override
			public boolean isId(final String id) {
				return e.isId(id);
			}

			@Override
			public boolean isStyleClass(final String name) {
				return e.isStyleClass(name);
			}

			@Override
			public boolean matches(final AttributeCondition condition) {
				// HTML attribute names are case-insensitive (codex review)
				final String name = condition.getLocalName().toLowerCase(Locale.ROOT);
				String value = e.atts.getValue(name);
				if (value == null) {
					value = e.atts.getValue("", name);
				}
				return condition.matches(value, true);
			}
		};
	}

	/** The selectors in :not(), :is() or :where(), null for any other member. */
	static List<CSSSelector> nested(final ICSSSelectorMember member) {
		return switch (member) {
		case CSSSelectorMemberNot not -> not.getAllSelectors();
		case CSSSelectorMemberPseudoIs is -> is.getAllSelectors();
		case CSSSelectorMemberPseudoWhere where -> where.getAllSelectors();
		default -> null;
		};
	}

	static boolean matches(final Iterable<ICSSSelectorMember> compound, final Subject e) {
		for (final ICSSSelectorMember member : compound) {
			final boolean matched;
			if (member instanceof CSSSelectorSimpleMember simple) {
				final String value = simple.getValue();
				if (simple.isHash()) {
					matched = e.isId(value.substring(1));
				} else if (simple.isClass()) {
					matched = e.isStyleClass(Tokens.unescape(value.substring(1)));
				} else {
					matched = !simple.isPseudo() && (value.equals("*") || e.isType(value));
				}
			} else if (member instanceof CSSSelectorAttribute attr) {
				matched = e.matches(SelectorConverter.convertAttribute(attr));
			} else {
				final List<CSSSelector> nested = nested(member);
				matched = nested != null && nested.stream().anyMatch(s -> matches(s.getAllMembers(), e))
						!= member instanceof CSSSelectorMemberNot;
			}
			if (!matched) {
				return false;
			}
		}
		return true;
	}

	/** The specificity of a compound in classes, types left out. */
	private static int specificity(final Iterable<ICSSSelectorMember> compound) {
		int classes = 0;
		for (final ICSSSelectorMember member : compound) {
			if (member instanceof CSSSelectorSimpleMember simple) {
				classes += simple.isHash() ? ID : simple.isClass() || simple.isPseudo() ? 1 : 0;
			} else if (member instanceof CSSSelectorAttribute) {
				++classes;
			} else if (!(member instanceof CSSSelectorMemberPseudoWhere) && nested(member) != null) {
				classes += nested(member).stream().mapToInt(s -> specificity(s.getAllMembers())).max().orElse(0);
			}
		}
		return classes;
	}
}
