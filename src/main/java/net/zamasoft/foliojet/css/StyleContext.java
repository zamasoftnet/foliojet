package net.zamasoft.foliojet.css;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

import net.zamasoft.foliojet.css.selector.AttributeCondition;
import net.zamasoft.foliojet.css.selector.CombinatorSelector;
import net.zamasoft.foliojet.css.selector.Condition;
import net.zamasoft.foliojet.css.selector.ElementSelector;
import net.zamasoft.foliojet.css.selector.HasAnchorCondition;
import net.zamasoft.foliojet.css.selector.NthCondition;
import net.zamasoft.foliojet.css.selector.PseudoElementSelector;
import net.zamasoft.foliojet.css.selector.Selector;
import net.zamasoft.foliojet.css.selector.Selector.SelectorType;
import net.zamasoft.foliojet.css.selector.SelectorListCondition;
import net.zamasoft.foliojet.css.selector.SimpleSelector;
import net.zamasoft.foliojet.css.container.ContainerQuery;
import net.zamasoft.foliojet.ua.SelectorFacts;
import net.zamasoft.foliojet.xml.vocab.XHTML;

public class StyleContext {

	private static final Logger LOG = Logger.getLogger(StyleContext.class.getName());

	/** List of ancestor elements. */
	private final List<CSSElement> elementStack = new ArrayList<CSSElement>();

	public final CSSStyleSheet styleSheet;

	/**
	 * Results collected by the STRUCTURE_SCAN pass for pseudo-classes whose results
	 * are not final until an element ends (:has() and :last-child variants). See
	 * "two-pass control mode" in the development plan.
	 */
	private final SelectorFacts selectorFacts;

	public StyleContext(CSSStyleSheet styleSheet, SelectorFacts selectorFacts) {
		this.styleSheet = styleSheet;
		this.selectorFacts = selectorFacts;
	}

	/**
	 * Notifies the start of an element.
	 *
	 * @param ce
	 */
	public void startElement(CSSElement ce) {
		this.elementStack.add(ce);
	}

	/**
	 * Notifies the end of an element.
	 */
	public void endElement() {
		CSSElement ce = (CSSElement) this.elementStack.remove(this.elementStack.size() - 1);
	}

	/**
	 * Returns the corresponding style declarations at the start of a page (named
	 * pages; merge in ascending specificity (f,g,h), then source order, with later declarations winning).
	 *
	 * @param page     page pseudo-element (first/left/right pseudo-classes)
	 * @param pageName current page name (null=unnamed)
	 * @param blank    as for {@link #pageMarginBoxes(CSSElement, String, boolean)}
	 */
	public Declaration pageContext(CSSElement page, String pageName, boolean blank) {
		final Declaration result = new Declaration();
		for (final PageRule rule : this.matchingPageRules(page, pageName, blank)) {
			result.merge(rule.declaration);
		}
		return result;
	}

	/**
	 * Returns margin box declarations that apply to the page
	 * (the merge order matches {@link #pageContext(CSSElement, String, boolean)}).
	 */
	public Map<MarginBoxName, Declaration> pageMarginBoxes(CSSElement page) {
		return this.pageMarginBoxes(page, null);
	}

	public Map<MarginBoxName, Declaration> pageMarginBoxes(CSSElement page, String pageName) {
		return this.pageMarginBoxes(page, pageName, false);
	}

	/**
	 * @param blank whether this is a page with no content created by a forced page break ({@code @page :blank},
	 *                           2026-10-04). Known only at page rendering time, so only this method
	 *                           (margin boxes) receives it
	 */
	public Map<MarginBoxName, Declaration> pageMarginBoxes(CSSElement page, String pageName, boolean blank) {
		final Map<MarginBoxName, Declaration> result = new EnumMap<MarginBoxName, Declaration>(MarginBoxName.class);
		for (final PageRule rule : this.matchingPageRules(page, pageName, blank)) {
			for (Map.Entry<MarginBoxName, Declaration> e : rule.marginBoxes.entrySet()) {
				result.computeIfAbsent(e.getKey(), k -> new Declaration()).merge(e.getValue());
			}
		}
		return result;
	}

	/** Where the page being styled is, for {@code @page :nth()} (2026-10-28; set by the page sequence). */
	private PagePosition pagePosition = PagePosition.NONE;

	public void setPagePosition(final PagePosition pagePosition) {
		this.pagePosition = pagePosition;
	}

	/** Returns matching rules in ascending specificity (source order for ties). */
	private List<PageRule> matchingPageRules(CSSElement page, String pageName, boolean blank) {
		byte pseudo = blank ? PageRule.PSEUDO_BLANK : 0;
		if (page.isPseudoClass(CSSElement.PC_FIRST)) {
			pseudo |= PageRule.PSEUDO_FIRST;
		}
		if (page.isPseudoClass(CSSElement.PC_LEFT)) {
			pseudo |= PageRule.PSEUDO_LEFT;
		}
		if (page.isPseudoClass(CSSElement.PC_RIGHT)) {
			pseudo |= PageRule.PSEUDO_RIGHT;
		}
		if (page == CSSElement.PAGE_SINGLE_FIRST || page == CSSElement.PAGE_SINGLE) {
			pseudo |= PageRule.PSEUDO_SINGLE;
		}
		final List<PageRule> matched = new ArrayList<PageRule>();
		for (final PageRule rule : this.styleSheet.pageRules) {
			if (rule.matches(pageName, pseudo, this.pagePosition)) {
				matched.add(rule);
			}
		}
		// Stable sort: preserve source order for equal specificity.
		matched.sort(java.util.Comparator.comparingInt(PageRule::specificity));
		return matched;
	}

	/**
	 * Merges the style declarations for the current element with the given declarations.
	 *
	 * @return
	 */
	public Declaration merge(Declaration declaration) {
		// Pseudo-elements (::before, ::marker, ::first-line...) apply the result in one go: the important declarations
		// in reversed layer order go at its end (2026-10-08). Without them an important declaration of a later
		// @layer won over an earlier layer's on a pseudo-element, the reverse of CSS Cascade 5 and of the element path
		// (StyleApplier).
		final Declaration[] important = new Declaration[1];
		declaration = this.merge(declaration, null, important);
		if (important[0] != null) {
			declaration.mergeImportant(important[0]);
		}
		return declaration;
	}

	/**
	 * @param importantOut if non-null and layered rules exist, receives at index 0
	 *                                         the important declarations merged in reverse order
	 */
	public Declaration merge(Declaration declaration, Declaration[] userAgentOut, Declaration[] importantOut) {

		if (this.elementStack.isEmpty()) {
			return declaration;
		}
		// Match only candidate rules from the rightmost selector index.
		final CSSElement top = (CSSElement) this.elementStack.get(this.elementStack.size() - 1);

		// Accumulate :has() results (truth values are not final until an element ends: a single pass records them
		// on the elements, passes that carry them over in SelectorFacts; see "two-pass control mode" in the
		// development plan).
		if (this.selectorFacts != null) {
			recordHasFacts(this.styleSheet.getHasConditions(), this.elementStack, this.selectorFacts);
		}

		final boolean stackByGuess = this.selectorFacts != null && !this.selectorFacts.isAcrossPasses()
				&& this.elementStack.stream().anyMatch(e -> ((CSSElement) e).hasMatches != null);

		final List<List<Rule>> buckets = this.styleSheet.candidateBuckets(top);

		// Results that are final
		List<Rule> result = null;
		for (List<Rule> bucket : buckets) {
		for (Rule rule : bucket) {
			if ((matchesFromPath(rule.getSelector(), this.elementStack, this.selectorFacts)
					|| stackByGuess && this.raisesByGuess(rule))
					&& containerQueryMatches(rule.getContainerQuery(), this.elementStack)) {
				if (result == null) {
					result = new ArrayList<Rule>();
				}
				result.add(rule);
			}
		}
		}

		if (result == null) {
			return declaration;
		}
		if (declaration == null) {
			declaration = new Declaration();
		}

		// Sort by specificity, then source order in the document (SPEC CSS2 6.4.1).
		// Candidates arrive unordered across buckets, so explicitly compare source order (Rule.order).
		Collections.sort(result, RuleComparator.INSTANCE);
		// :is(.a, .b) is in two buckets; an element with both classes finds it in each.
		for (int i = result.size() - 1; i > 0; --i) {
			if (result.get(i) == result.get(i - 1)) {
				result.remove(i);
			}
		}

		// Merge
		final boolean guessed = (this.selectorFacts == null || !this.selectorFacts.isAcrossPasses())
				&& top.isOpen();
		if (guessed && hides(result) && !fixed(result) && !textOnly(top)) {
			result = this.showByGuess(result, buckets, top);
		}
		for (int i = 0; i < result.size(); ++i) {
			Rule rule = (Rule) result.get(i);
			if (guessed && hidesByGuess(rule)) {
				continue;
			}
			Declaration tempDecl = rule.getDeclaration();
			if (userAgentOut != null && rule.getOrigin() == Origin.USER_AGENT) {
				if (userAgentOut[0] == null) {
					userAgentOut[0] = new Declaration();
				}
				userAgentOut[0].merge(tempDecl);
				continue;
			}
			declaration.merge(tempDecl);
		}
		// **Combining @layer and !important**: layer order reverses among important declarations
		// (CSS Cascade 5). Only when two or more rules use layers, prepare
		// the material for applying important declarations again in reverse order (2026-08-03).
		if (importantOut != null && usesLayers(result)) {
			final List<Rule> importantRules = new ArrayList<Rule>(result);
			Collections.sort(importantRules, RuleComparator.IMPORTANT);
			final Declaration importantDecl = new Declaration();
			for (int i = 0; i < importantRules.size(); ++i) {
				if (guessed && hidesByGuess(importantRules.get(i))) {
					continue;
				}
				importantDecl.merge(importantRules.get(i).getDeclaration());
			}
			importantOut[0] = importantDecl;
		}
		return declaration;
	}

	/**
	 * Whether a rule that gives a positive z-index would match had the open elements met no :has() yet (one pass,
	 * 2026-12-25). A :not(:has(...)) of an open element held for the first boxes in it, which have their z-index by such
	 * rules already, and boxes are stacked by comparing theirs. The cover block of WordPress 7.2 gives a z-index of 1 to
	 * its background and to its contents by .wp-block-cover:not(.wp-block-cover:has(background + contents)): the
	 * contents met the :has(), got none, and lay under the background (tireguru.net).
	 */
	private boolean raisesByGuess(final Rule rule) {
		if (!raises(rule.getDeclaration())) {
			return false;
		}
		final Condition[][] found = new Condition[this.elementStack.size()][];
		for (int i = 0; i < found.length; ++i) {
			final CSSElement open = (CSSElement) this.elementStack.get(i);
			found[i] = open.hasMatches;
			open.hasMatches = null;
		}
		try {
			return matchesFromPath(rule.getSelector(), this.elementStack, this.selectorFacts);
		} finally {
			for (int i = 0; i < found.length; ++i) {
				((CSSElement) this.elementStack.get(i)).hasMatches = found[i];
			}
		}
	}

	/** Whether the declaration sets a positive z-index. */
	private static boolean raises(final Declaration declaration) {
		for (int i = 0; i < declaration.getLength(); ++i) {
			if (declaration.get(i) instanceof net.zamasoft.foliojet.css.property.CompositeProperty composite) {
				for (final net.zamasoft.foliojet.css.property.CompositeProperty.Entry entry : composite.getEntries()) {
					if (entry.getPrimitivePropertyInfo() == net.zamasoft.foliojet.css.impl.property.box.ZIndex.INFO
							&& entry.getValue() instanceof net.zamasoft.foliojet.css.value.IntegerValue z
							&& z.getInteger() > 0) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/**
	 * Whether a rule that matched an element still open (one pass) hides it, with a :not() of the element that has a
	 * :has() in it (2026-12-05); such a rule is not applied. The element's own style is built at its start, before its
	 * children, so a :has() of its own is not known yet and counts as false: :not(:has(...)) holds, as it does for most
	 * elements, which have no such child (arXiv's .ltx_table:not(:has(>.ltx_flex_table)){overflow:auto hidden}). The
	 * guess does not hide what may be content: ul:not(:has(> li, > ul, > a)){display:none} hid the address list in
	 * the footer of courts.go.jp. The whole rule is left out, not only its display: none: the rest of such a rule
	 * collapses what it hides, and the width: 0 and height: 0 left of div.badge-list:not(:has(*)){display:none;width:0;
	 * height:0} stacked the badges of lrt.lt over the headline under the image. A first form that did not match such a :not() at all lost the
	 * overflow of arXiv's tables (the text after a wide table ran over it) and the caption style of bram.us
	 * (figure:not(figure:has(> blockquote)) figcaption, decided by what came before the caption).
	 */
	private static boolean hidesByGuess(final Rule rule) {
		return notHasOnSubject(rule.getSelector().getSimpleSelector()) && display(rule.getDeclaration()) < 0;
	}

	/** Whether the subject compound has a :not() with a :has() in it. */
	private static boolean notHasOnSubject(final SimpleSelector subject) {
		if (subject.getSelectorType() != SelectorType.ELEMENT_NODE_SELECTOR) {
			return false;
		}
		for (Condition condition : ((ElementSelector) subject).getConditions()) {
			if (condition.getConditionType() == Condition.ConditionType.NOT_CONDITION) {
				for (Selector nested : ((SelectorListCondition) condition).getSelectors()) {
					for (Selector s = nested; s != null; s = s instanceof CombinatorSelector c
							? c.getAncestorSelector()
							: null) {
						if (containsHas(s.getSimpleSelector())) {
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	/**
	 * The rules that matched an element still open (one pass), with those that show it by a :has() of its own, applied
	 * as if the :has() held (2026-12-05). Called when the rules that matched hide the element. Its :has() is not known
	 * yet and counts as false, so a box hidden until a :has() shows it stayed hidden: the technical specifications of
	 * Apple's product pages, #sections .group-wrap-layout{display:none} and
	 * #sections .group-wrap-layout:has(>*:not(.inactive)){display:grid}, were left out whole. As in
	 * {@link #hidesByGuess}, the guess does not hide what may be content. A rule that hides the element after such a
	 * rule (in the cascade) still does. A rule that shows the element invisible (visibility: hidden or collapse) shows
	 * no content, only space, and is not guessed (2026-12-14, measured round 54 of COPPER 4, a1.hr: the empty custom
	 * elements a1-webshop-provider and a1-notify-modal, hidden by :not(:defined){display:none}, were shown by the
	 * loader's placeholder html:not(.ce-ready) body>:not(:defined):has(:not(:defined)>:not(:defined)){display:block;
	 * visibility:hidden;height:calc(100vh + 2rem)}, and left four blank pages).
	 */
	private List<Rule> showByGuess(final List<Rule> result, final List<List<Rule>> buckets, final CSSElement top) {
		List<Rule> shown = null;
		for (final List<Rule> bucket : buckets) {
			for (final Rule rule : bucket) {
				final SimpleSelector subject = rule.getSelector().getSimpleSelector();
				final List<Condition> has = namesElement(subject) ? hasOnSubject(subject) : null;
				if (has == null || display(rule.getDeclaration()) <= 0 || invisible(rule.getDeclaration())
						|| result.contains(rule) || shown != null && shown.contains(rule)) {
					continue;
				}
				if (top.withHasMatches(has,
						() -> matchesFromPath(rule.getSelector(), this.elementStack, this.selectorFacts)
								&& containerQueryMatches(rule.getContainerQuery(), this.elementStack))) {
					if (shown == null) {
						shown = new ArrayList<Rule>(result);
					}
					shown.add(rule);
				}
			}
		}
		if (shown == null) {
			return result;
		}
		Collections.sort(shown, RuleComparator.INSTANCE);
		return shown;
	}

	/**
	 * Whether the compound asks for an id, a class or an attribute of the element, so that the rule was written for it
	 * (2026-12-25, measured round 117: adventhealth.com's closed menu, nav.hidden{display:none}, was shown by
	 * :has(>[type=checkbox]:not([data-fs-field-id])){display:grid}, a rule for the labels of check boxes that any
	 * element may meet).
	 */
	private static boolean namesElement(final SimpleSelector subject) {
		if (subject.getSelectorType() != SelectorType.ELEMENT_NODE_SELECTOR) {
			return false;
		}
		for (final Condition condition : ((ElementSelector) subject).getConditions()) {
			switch (condition.getConditionType()) {
			case ID_CONDITION, CLASS_CONDITION, ATTRIBUTE_CONDITION, ONE_OF_ATTRIBUTE_CONDITION,
					BEGIN_HYPHEN_ATTRIBUTE_CONDITION, PREFIX_ATTRIBUTE_CONDITION, SUFFIX_ATTRIBUTE_CONDITION,
					SUBSTRING_ATTRIBUTE_CONDITION, IS_CONDITION, WHERE_CONDITION:
				return true;
			default:
				break;
			}
		}
		return false;
	}

	/**
	 * Whether the element is an HTML one whose content is text, never elements (2026-12-12): a :has() of its own never
	 * holds in a browser, and is not guessed. The pages of nixtlaverse.nixtla.io printed their style sheets and the
	 * JSON of their templates, over a hundred pages, by :has(>[data-component-part="step-title"]){display:flex!important}
	 * (a template's content is not its children in a browser).
	 */
	private static boolean textOnly(final CSSElement element) {
		if (!XHTML.URI.equals(element.uri) || element.lName == null) {
			return false;
		}
		return switch (element.lName) {
		case "script", "style", "template", "title", "textarea", "xmp", "iframe", "noembed", "noframes", "plaintext" ->
			true;
		default -> false;
		};
	}

	/**
	 * The :has() conditions of the subject compound itself (not those in its :not()...) that may hold, or null. What
	 * comes after the element ({@code :has(+ .x)}) is not its content, and stays false in one pass; an argument that
	 * needs a reader's action ({@code :has(:hover)}) is false on paper; an arrangement of the content
	 * ({@code :has(> .a:first-child + .b)}) is not guessed (see {@link #guessable}).
	 */
	private static List<Condition> hasOnSubject(final SimpleSelector subject) {
		if (subject.getSelectorType() != SelectorType.ELEMENT_NODE_SELECTOR) {
			return null;
		}
		List<Condition> has = null;
		for (final Condition condition : ((ElementSelector) subject).getConditions()) {
			if (condition.getConditionType() == Condition.ConditionType.HAS_CONDITION && guessable(condition)) {
				if (has == null) {
					has = new ArrayList<Condition>(1);
				}
				has.add(condition);
			}
		}
		return has;
	}

	/**
	 * Whether no argument of the :has() has a sibling combinator ({@code + x}, {@code ~ x}, {@code > a + b}) or a
	 * compound with a pseudo-class of a reader's action, which never matches on paper, or of a position among siblings
	 * ({@code :first-child}, {@code :nth-child()}...). What comes after the element is not its content; an arrangement of
	 * the content picks one shape of it rather than asking for content, and is as likely false as true (2026-12-06:
	 * Eleventy's tab panels after the first, hidden by
	 * seven-minute-tabs:not(:defined) [role=tabpanel]~[role=tabpanel]{display:none}, were all shown by its layout rule
	 * [role=tabpanel]:not([hidden]):has(>.codetitle:first-child+.syntax-highlight:last-child){display:flex}, which
	 * none of them matched).
	 */
	private static boolean guessable(final Condition has) {
		for (final Selector argument : ((SelectorListCondition) has).getSelectors()) {
			Selector s = argument;
			while (s instanceof CombinatorSelector c) {
				if (byReader(c.getSimpleSelector()) || byPosition(c.getSimpleSelector())
						|| c.getSelectorType() == SelectorType.DIRECT_ADJACENT_SELECTOR
						|| c.getSelectorType() == SelectorType.GENERAL_ADJACENT_SELECTOR) {
					return false;
				}
				s = c.getAncestorSelector();
			}
			// the leftmost compound: the element itself when the argument starts with a combinator
			if (byReader(s.getSimpleSelector()) || byPosition(s.getSimpleSelector())) {
				return false;
			}
		}
		return true;
	}

	/** Whether the compound has a pseudo-class of a position among siblings. */
	private static boolean byPosition(final SimpleSelector compound) {
		if (!(compound instanceof ElementSelector e)) {
			return false;
		}
		for (final Condition c : e.getConditions()) {
			switch (c.getConditionType()) {
			case NTH_CHILD_CONDITION, NTH_OF_TYPE_CONDITION, NTH_LAST_CHILD_CONDITION, NTH_LAST_OF_TYPE_CONDITION,
					LAST_CHILD_CONDITION, ONLY_CHILD_CONDITION, LAST_OF_TYPE_CONDITION, ONLY_OF_TYPE_CONDITION:
				return true;
			case PSEUDO_CLASS_CONDITION:
				if ("first-child".equalsIgnoreCase(c.getValue())) {
					return true;
				}
				break;
			default:
				break;
			}
		}
		return false;
	}

	/** The pseudo-classes of a reader's action or of the address (never true on paper, see evaluateCondition). */
	private static final java.util.Set<String> BY_READER = java.util.Set.of("hover", "active", "focus",
			"focus-visible", "focus-within", "target", "target-within", "visited");

	/** Whether the compound has a pseudo-class of {@link #BY_READER}. */
	private static boolean byReader(final SimpleSelector compound) {
		if (!(compound instanceof ElementSelector e)) {
			return false;
		}
		for (final Condition c : e.getConditions()) {
			if (c.getConditionType() == Condition.ConditionType.PSEUDO_CLASS_CONDITION && c.getValue() != null
					&& BY_READER.contains(c.getValue().toLowerCase(java.util.Locale.ROOT))) {
				return true;
			}
		}
		return false;
	}

	/** Whether the last of the rules, in cascade order, that sets display sets none (rules hidesByGuess leaves out aside). */
	private static boolean hides(final List<Rule> rules) {
		for (int i = rules.size() - 1; i >= 0; --i) {
			final Rule rule = rules.get(i);
			final int display = display(rule.getDeclaration());
			if (display != 0 && !hidesByGuess(rule)) {
				return display < 0;
			}
		}
		return false;
	}

	/**
	 * Whether the last of the rules, in cascade order, that sets position sets fixed. A hidden fixed box is an overlay
	 * opened by the reader (a modal, a popup), not content: showByGuess leaves it hidden (2026-12-09, real-site round
	 * 29, boost.org: .modal-overlay{display:none;position:fixed} was shown by body.v3>div:has(>.min-vh-110)
	 * {display:flex}, which its content does not meet, and its empty 70vw frame covered the page's head).
	 */
	private static boolean fixed(final List<Rule> rules) {
		for (int i = rules.size() - 1; i >= 0; --i) {
			final Declaration declaration = rules.get(i).getDeclaration();
			for (int j = declaration.getLength() - 1; j >= 0; --j) {
				if (declaration.get(j) instanceof net.zamasoft.foliojet.css.property.CompositeProperty composite) {
					for (final net.zamasoft.foliojet.css.property.CompositeProperty.Entry entry : composite
							.getEntries()) {
						if (entry.getPrimitivePropertyInfo() == net.zamasoft.foliojet.css.impl.property.box.CSSPosition.INFO) {
							return entry.getValue() == net.zamasoft.foliojet.css.value.PositionValue.FIXED_VALUE;
						}
					}
				}
			}
		}
		return false;
	}

	/** -1 when the declaration sets display: none, 1 when it sets another display, 0 when it sets none. */
	private static int display(final Declaration declaration) {
		int display = 0;
		for (int i = 0; i < declaration.getLength(); ++i) {
			if (declaration.get(i) instanceof net.zamasoft.foliojet.css.property.CompositeProperty composite) {
				for (final net.zamasoft.foliojet.css.property.CompositeProperty.Entry entry : composite.getEntries()) {
					if (entry.getPrimitivePropertyInfo() == net.zamasoft.foliojet.css.impl.property.box.Display.INFO) {
						display = entry.getValue() == net.zamasoft.foliojet.css.value.DisplayValue.NONE_VALUE ? -1 : 1;
					}
				}
			}
		}
		return display;
	}

	/** Whether the declaration sets visibility: hidden or collapse (see {@link #showByGuess}). */
	private static boolean invisible(final Declaration declaration) {
		boolean invisible = false;
		for (int i = 0; i < declaration.getLength(); ++i) {
			if (declaration.get(i) instanceof net.zamasoft.foliojet.css.property.CompositeProperty composite) {
				for (final net.zamasoft.foliojet.css.property.CompositeProperty.Entry entry : composite.getEntries()) {
					if (entry.getPrimitivePropertyInfo() == net.zamasoft.foliojet.css.impl.property.box.Visibility.INFO) {
						invisible = entry.getValue() != net.zamasoft.foliojet.css.value.VisibilityValue.VISIBLE_VALUE;
					}
				}
			}
		}
		return invisible;
	}

	/** Whether any rule belongs to a layer (whether a reverse merge is worthwhile). */
	private static boolean usesLayers(final List<Rule> rules) {
		for (int i = 0; i < rules.size(); ++i) {
			if (rules.get(i).getLayer() != Rule.NO_LAYER) {
				return true;
			}
		}
		return false;
	}

	/** Results of matching a compound and the rest of the selector to its left (as WebKit's SelectorChecker). */
	private static final byte MATCHES = 0, FAILS_LOCALLY = 1, FAILS_ALL_SIBLINGS = 2, FAILS_COMPLETELY = 3;

	/**
	 * Determines whether selector (which may contain a combinator chain) matches
	 * starting from the last element in path. Shared by top-level rule evaluation
	 * in {@link #merge} and argument evaluation for :is()/:where()/:not()/:has(),
	 * whose arguments may contain descendant (space), child (&gt;), adjacent sibling (+),
	 * or general sibling (~) combinators (2026-07-19: unified duplicated logic).
	 *
	 * <p>
	 * Backtracks as WebKit's SelectorChecker does (2026-10-26): when the rest of the selector fails from the nearest
	 * ancestor or sibling matching a compound, the farther ones are tried. Until then the nearest one was taken and
	 * never retried, so {@code .a > .b .c} missed a {@code .c} inside two nested {@code .b}, and {@code .p + .q .d} one
	 * inside two nested {@code .q}, which browsers match. The failures are graded to prune the search: one that holds
	 * for every sibling (an ancestor did not match) or for every farther ancestor (the ancestors ran out) stops the
	 * loops that could not change it, so a match costs about path length × compounds.
	 * </p>
	 *
	 * <p>
	 * Non-recursive: the compounds are matched right to left and each one owns one frame of the arrays below (a
	 * compound only calls the one to its left), so the depth is the number of compounds, not the depth of the tree.
	 * </p>
	 *
	 * @param selector selector to evaluate
	 * @param path     ancestor chain ending at the target element (most distant ancestor first);
	 *                                 even if an adjacent or general sibling combinator moves the target
	 *                                 to a sibling outside this path, the remaining prefix still serves
	 *                                 as its ancestors because siblings share the same parent
	 * @param facts    results collected by STRUCTURE_SCAN for pseudo-classes requiring lookahead
	 *                                 (:has() and :last-child variants); may be null if unavailable
	 */
	private static boolean matchesFromPath(Selector selector, List<CSSElement> path, SelectorFacts facts) {
		// The rightmost compound first: most candidate rules fail there, before anything is allocated.
		if (!evaluateSimpleSelector(selector.getSimpleSelector(), path, facts)) {
			return false;
		}
		if (!(selector instanceof CombinatorSelector)) {
			return true;
		}
		// Compound i (0 = the rightmost, n = the leftmost) and the combinator between compound i and i + 1.
		int n = 0;
		for (Selector s = selector; s instanceof CombinatorSelector c; s = c.getAncestorSelector()) {
			++n;
		}
		final SimpleSelector[] compound = new SimpleSelector[n + 1];
		final SelectorType[] combinator = new SelectorType[n];
		Selector s = selector;
		for (int i = 0; i < n; ++i) {
			final CombinatorSelector c = (CombinatorSelector) s;
			compound[i] = c.getSimpleSelector();
			combinator[i] = c.getSelectorType();
			s = c.getAncestorSelector();
		}
		compound[n] = s.getSimpleSelector();

		// Frame i: the element compound i is matched against (its ancestors are path[0, ancestors[i])), the next
		// ancestor index to try for compound i + 1 and the last sibling tried for it.
		final int[] ancestors = new int[n + 1];
		final CSSElement[] element = new CSSElement[n + 1];
		final int[] next = new int[n + 1];
		final CSSElement[] sibling = new CSSElement[n + 1];
		final boolean[] entered = new boolean[n + 1];
		ancestors[0] = path.size() - 1;
		element[0] = path.get(path.size() - 1);
		entered[0] = true;
		next[0] = ancestors[0] - 1;
		int i = 0;
		// What frame i + 1 returned to frame i, or -1 before frame i calls it.
		byte returned = -1;
		for (;;) {
			byte result = -1;
			if (!entered[i]) {
				entered[i] = true;
				returned = -1;
				if (!evaluateSimpleSelector(compound[i], view(path, ancestors[i], element[i]), facts)) {
					result = FAILS_LOCALLY;
				} else if (i == n) {
					result = MATCHES;
				} else {
					next[i] = ancestors[i] - 1;
					sibling[i] = null;
				}
			}
			if (result == -1) {
				CSSElement call = null;
				int callAncestors = 0;
				switch (combinator[i]) {
				case DESCENDANT_SELECTOR:
					if (compound[i].getSelectorType() != SelectorType.PSEUDO_ELEMENT_SELECTOR) {
						if (returned == MATCHES || returned == FAILS_COMPLETELY) {
							result = returned;
						} else if (next[i] < 0) {
							result = FAILS_COMPLETELY;
						} else {
							callAncestors = next[i]--;
							call = path.get(callAncestors);
						}
						break;
					}
					// A pseudo-element hangs on its originating element, as a child does.
				case CHILD_SELECTOR:
					// Pseudo-element ancestors that the compound does not match are passed over.
					if (returned != -1 && !(returned == FAILS_LOCALLY && path.get(next[i] + 1).isPseudoElement())) {
						result = returned == MATCHES || returned == FAILS_COMPLETELY ? returned : FAILS_ALL_SIBLINGS;
					} else if (next[i] < 0) {
						result = FAILS_COMPLETELY;
					} else {
						callAncestors = next[i]--;
						call = path.get(callAncestors);
					}
					break;
				case DIRECT_ADJACENT_SELECTOR:
					if (returned != -1) {
						result = returned;
					} else if ((call = element[i].precedingElement) == null) {
						result = FAILS_ALL_SIBLINGS;
					} else {
						callAncestors = ancestors[i];
					}
					break;
				case GENERAL_ADJACENT_SELECTOR:
					if (returned == MATCHES || returned == FAILS_ALL_SIBLINGS || returned == FAILS_COMPLETELY) {
						result = returned;
					} else if ((call = precedingMatch(compound[i + 1], sibling[i] == null ? element[i] : sibling[i],
							path.subList(0, ancestors[i]), facts)) == null) {
						result = FAILS_ALL_SIBLINGS;
					} else {
						sibling[i] = call;
						callAncestors = ancestors[i];
					}
					break;
				default:
					throw new IllegalStateException(String.valueOf(combinator[i]));
				}
				if (result == -1) {
					++i;
					ancestors[i] = callAncestors;
					element[i] = call;
					entered[i] = false;
					continue;
				}
			}
			if (i == 0) {
				return result == MATCHES;
			}
			--i;
			returned = result;
		}
	}

	/** The ancestor chain ending at {@code e}, whose ancestors are {@code path[0, ancestors)}. */
	private static List<CSSElement> view(final List<CSSElement> path, final int ancestors, final CSSElement e) {
		return ancestors < path.size() && path.get(ancestors) == e ? path.subList(0, ancestors + 1)
				: withLast(path.subList(0, ancestors), e);
	}

	/**
	 * Accumulates :has() results. Use the current element (the end of path) as a new candidate,
	 * check each of its ancestors (every path element except the last), and record
	 * true results in facts. Do not recheck ancestors already known to be true:
	 * :has() tests existence within a subtree, so a true result
	 * never changes. Calling this throughout the document incrementally accumulates
	 * :has() truth values that become final when elements end. A single pass cannot finish this,
	 * so callers must invoke it across passes; see "two-pass control mode" in the development plan.
	 * A single pass records them on the subjects ({@link #hasMatch}).
	 *
	 * @param hasConditions all :has() conditions in the document (in document order)
	 * @param path          ancestor chain (current element last)
	 * @param facts         destination for recorded results
	 */
	private static void recordHasFacts(List<Condition> hasConditions, List<CSSElement> path, SelectorFacts facts) {
		if (hasConditions.isEmpty() || path.size() < 2) {
			// Without an ancestor, there can be no subject for :has().
			return;
		}
		final boolean onElements = !facts.isAcrossPasses();
		for (Condition hasCondition : hasConditions) {
			for (Selector relativeSelector : ((SelectorListCondition) hasCondition).getSelectors()) {
				if (startsWithSubject(relativeSelector)) {
					recordRelativeSubjects(hasCondition, relativeSelector, path, facts, onElements);
					continue;
				}
				for (int sIndex = path.size() - 2; sIndex >= 0; --sIndex) {
					CSSElement subject = path.get(sIndex);
					if (onElements && subject.elementKey < 0) {
						// A pseudo or synthetic element (some are shared constants)
						continue;
					}
					if (hasMatch(subject, hasCondition, facts)) {
						continue;
					}
					List<CSSElement> subPath = path.subList(sIndex + 1, path.size());
					if (matchesFromPath(relativeSelector, subPath, facts)) {
						if (onElements) {
							subject.setHasMatch(hasCondition);
						} else {
							facts.setHasMatch(subject.elementKey, hasCondition);
						}
					}
				}
			}
		}
	}

	/**
	 * Records the subjects of a relative selector that starts with a combinator ({@code :has(> x)}, {@code :has(+ x)},
	 * {@code :has(~ x)}) for the current element (2026-11-30). Its leftmost compound, the subject
	 * ({@link HasAnchorCondition}), never matches, so matching walks every element the combinators lead to from the
	 * current one and offers each to it: those are the subjects. The matcher drops a branch only when the subjects it
	 * would reach are a part of those of a branch tried already.
	 */
	private static void recordRelativeSubjects(final Condition hasCondition, final Selector relativeSelector,
			final List<CSSElement> path, final SelectorFacts facts, final boolean onElements) {
		facts.beginHasSubjects();
		final List<CSSElement> subjects;
		try {
			matchesFromPath(relativeSelector, path, facts);
		} finally {
			subjects = facts.endHasSubjects();
		}
		for (final CSSElement subject : subjects) {
			if (onElements && subject.elementKey < 0) {
				// A pseudo or synthetic element (some are shared constants)
				continue;
			}
			if (hasMatch(subject, hasCondition, facts)) {
				continue;
			}
			if (onElements) {
				subject.setHasMatch(hasCondition);
			} else {
				facts.setHasMatch(subject.elementKey, hasCondition);
			}
		}
	}

	/** Whether the leftmost compound of a selector is the subject of a relative {@code :has()} argument. */
	private static boolean startsWithSubject(final Selector selector) {
		Selector s = selector;
		while (s instanceof CombinatorSelector c) {
			s = c.getAncestorSelector();
		}
		return s.getSimpleSelector() instanceof ElementSelector e
				&& e.getConditions().contains(HasAnchorCondition.INSTANCE);
	}

	/**
	 * Whether {@code hasCondition} was found true for {@code ce}: on the element in a single pass, by element key
	 * when the facts are kept across passes ({@link SelectorFacts#isAcrossPasses()}, 2026-10-11).
	 */
	private static boolean hasMatch(CSSElement ce, Condition hasCondition, SelectorFacts facts) {
		if (facts == null) {
			return false;
		}
		if (!facts.isAcrossPasses()) {
			return ce.elementKey >= 0 && ce.isHasMatch(hasCondition);
		}
		return facts.isHasMatch(ce.elementKey, hasCondition);
	}

	/**
	 * Matches {@code @container} queries (2026-08-15;
	 * development record §2/§6).
	 * Always matches if {@code query} is {@code null} (the rule is not inside
	 * {@code @container}). Otherwise, traverse the <b>ancestors</b> of the last path element
	 * (the current element) from nearest to farthest. Exclude the current element itself:
	 * an element cannot be its own container. Use only the first query container
	 * with a matching name (per the specification; do not combine multiple ancestors).
	 * If there is no such container, the query does not match.
	 *
	 * <p>
	 * The sizes are the ones each container holds ({@link CSSElement#getQueryContainer()}), estimated from the styles
	 * as it starts ({@code ContainerSizeEstimate}, 2026-10-11): any number of passes gives the same answer.
	 * {@code NaN}, a size not known, never matches.
	 * </p>
	 */
	private static boolean containerQueryMatches(ContainerQuery query, List<CSSElement> path) {
		if (query == null) {
			return true;
		}
		final String name = query.getName();
		for (int i = path.size() - 2; i >= 0; --i) {
			final CSSElement.QueryContainer container = path.get(i).getQueryContainer();
			if (container == null) {
				continue;
			}
			if (name != null && !containsName(container.names(), name)) {
				continue;
			}
			return !Double.isNaN(container.inline())
					&& query.getCondition().evaluate(container.inline(), container.em(), container.rem());
		}
		return false;
	}

	private static boolean containsName(String[] names, String name) {
		for (final String candidate : names) {
			if (candidate.equals(name)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The nearest preceding sibling of {@code ce} that matches {@code selector} with {@code ancestors} as its
	 * ancestors, or null (2026-10-11). A {@link Siblings.Memo} remembers the answer for the newest sibling asked
	 * about, so the next query walks back only over the siblings that came since: walking back to the first sibling
	 * each time was the square of the siblings. The chain itself is kept {@link Siblings#KEPT} siblings back at least.
	 */
	private static CSSElement precedingMatch(SimpleSelector selector, CSSElement ce, List<CSSElement> ancestors,
			SelectorFacts facts) {
		final CSSElement start = ce.precedingElement;
		if (start == null) {
			return null;
		}
		final Siblings siblings = start.siblings;
		final Siblings.Memo memo = siblings == null ? null : siblings.memo(selector, ancestors.size());
		if (memo != null && memo.cacheable && start.childIndex >= memo.scanned.childIndex) {
			CSSElement found = memo.match;
			for (CSSElement sib = start; sib != null
					&& sib.childIndex > memo.scanned.childIndex; sib = sib.precedingElement) {
				if (evaluateSimpleSelector(selector, withLast(ancestors, sib), facts)) {
					found = sib;
					break;
				}
			}
			memo.scanned = start;
			memo.match = found;
			return found;
		}
		// The first query, a selector whose answer may change (it has :has()), or a sibling before the one the memo
		// holds (a chain of sibling combinators)
		CSSElement sib = start;
		while (sib != null && !evaluateSimpleSelector(selector, withLast(ancestors, sib), facts)) {
			sib = sib.precedingElement;
		}
		if (siblings != null && memo == null) {
			siblings.addMemo(selector, new Siblings.Memo(ancestors.size(), !containsHas(selector), start, sib));
		}
		return sib;
	}

	/** Whether a {@code :has()} condition is in the selector, at any depth of its arguments. */
	private static boolean containsHas(SimpleSelector selector) {
		if (selector.getSelectorType() != SelectorType.ELEMENT_NODE_SELECTOR) {
			return false;
		}
		for (Condition condition : ((ElementSelector) selector).getConditions()) {
			switch (condition.getConditionType()) {
			case HAS_CONDITION:
			case HAS_ANCHOR_CONDITION:
				return true;
			case NOT_CONDITION:
			case IS_CONDITION:
			case WHERE_CONDITION:
				for (Selector nested : ((SelectorListCondition) condition).getSelectors()) {
					for (Selector s = nested; s != null; s = s instanceof CombinatorSelector c
							? c.getAncestorSelector()
							: null) {
						if (containsHas(s.getSimpleSelector())) {
							return true;
						}
					}
				}
				break;
			default:
				break;
			}
		}
		return false;
	}

	/**
	 * {@code :checked} as the document gives it (2026-11-25): a checkbox or radio button with the {@code checked}
	 * attribute, an option with {@code selected}. Pure-CSS tabs show the content after the checked radio button
	 * ({@code input:checked + label + .tab-content}); Sphinx's inline tabs on pip's documentation printed no tab.
	 */
	/**
	 * :defined (2026-12-09, real-site round 25, panasonic.jp: {@code :not(:defined)>*{display:none}} hid the whole page,
	 * as :defined matched nothing). No script runs, so only an HTML custom element (a name with a hyphen) or a
	 * customized built-in one (an is attribute) is undefined, as in a browser with scripts off.
	 */
	private static boolean isDefined(final CSSElement ce) {
		if (ce.lName == null || !XHTML.URI.equals(ce.uri)) {
			return true;
		}
		return !isCustomElementName(ce.lName) && (ce.atts == null || ce.atts.getValue("is") == null);
	}

	/** The names HTML keeps from custom elements, though they have a hyphen. */
	private static final java.util.Set<String> RESERVED_NAMES = java.util.Set.of("annotation-xml", "color-profile",
			"font-face", "font-face-src", "font-face-uri", "font-face-format", "font-face-name", "missing-glyph");

	/** Whether the name is a valid custom element name: a lower case ASCII letter first, a hyphen, no upper case. */
	private static boolean isCustomElementName(final String name) {
		if (name.isEmpty() || name.charAt(0) < 'a' || name.charAt(0) > 'z' || name.indexOf('-') == -1
				|| RESERVED_NAMES.contains(name)) {
			return false;
		}
		for (int i = 0; i < name.length(); ++i) {
			final char c = name.charAt(i);
			if (c >= 'A' && c <= 'Z') {
				return false;
			}
		}
		return true;
	}

	private static boolean isChecked(final CSSElement ce) {
		if (ce.atts == null || ce.lName == null || !XHTML.URI.equals(ce.uri)) {
			return false;
		}
		if (ce.lName.equalsIgnoreCase("input")) {
			final String type = ce.atts.getValue("type");
			return ("checkbox".equalsIgnoreCase(type) || "radio".equalsIgnoreCase(type))
					&& ce.atts.getValue("checked") != null;
		}
		return ce.lName.equalsIgnoreCase("option") && ce.atts.getValue("selected") != null;
	}

	private static List<CSSElement> withLast(List<CSSElement> ancestors, CSSElement last) {
		List<CSSElement> result = new ArrayList<CSSElement>(ancestors.size() + 1);
		result.addAll(ancestors);
		result.add(last);
		return result;
	}

	private static boolean evaluateSimpleSelector(SimpleSelector selector, List<CSSElement> path, SelectorFacts facts) {
		CSSElement ce = path.get(path.size() - 1);
		switch (selector.getSelectorType()) {
		// Element selector
		case ELEMENT_NODE_SELECTOR: {
			ElementSelector elementSelector = (ElementSelector) selector;
			if (ce.isPseudoElement()) {
				return false;
			}

			String name = elementSelector.getLocalName();
			if (name != null) {
				if (ce.uri != null && ce.uri.equals(XHTML.URI)) {
					name = name.toLowerCase(java.util.Locale.ROOT);
				}
				if (!name.equals(ce.lName)) {
					return false;
				}
			}
			for (Condition condition : elementSelector.getConditions()) {
				if (!evaluateCondition(condition, path, facts)) {
					return false;
				}
			}
			return true;
		}

		// Pseudo-element selector
		case PSEUDO_ELEMENT_SELECTOR: {
			if (!ce.isPseudoElement()) {
				return false;
			}
			PseudoElementSelector elementSelector = (PseudoElementSelector) selector;
			String name = elementSelector.getLocalName();
			return name.equals(ce.lName);
		}

		// Treat unsupported selectors as non-matching without stopping conversion.
		default:
			LOG.warning("未対応のセレクタです: " + selector.getSelectorType() + " " + selector);
			return false;
		}
	}

	/**
	 * Whether a language is the range of {@code :lang()} or begins with it and a hyphen, in any case (Selectors 3,
	 * and what Chrome does): {@code en} takes en and en-US, {@code en-US} takes en-US and en-US-x-a but not en,
	 * {@code zh-Hant} takes zh-Hant-TW. 2026-12-24: only the primary subtag was compared with the whole range, so
	 * {@code :lang(en-US)}, {@code :lang(zh-Hant)} and {@code :lang(pt-BR)} never held.
	 *
	 * @param tag {@link CSSElement#langTag}: the attribute as written (it was Java's canonical tag: lang="iw" was
	 *            "he"), in ASCII, so case is ignored in ASCII only ({@code :lang(\212A o)}, a Kelvin sign, is not ko)
	 */
	private static boolean langMatches(final String tag, final String range) {
		final int length = range.length();
		if (tag == null || length == 0 || tag.length() < length || tag.length() > length && tag.charAt(length) != '-') {
			return false;
		}
		for (int i = 0; i < length; ++i) {
			final char a = tag.charAt(i), b = range.charAt(i);
			if (a != b && (b > 'z' || Character.toLowerCase(a) != Character.toLowerCase(b))) {
				return false;
			}
		}
		return true;
	}

	private static boolean evaluateCondition(Condition condition, List<CSSElement> path, SelectorFacts facts) {
		CSSElement ce = path.get(path.size() - 1);
		switch (condition.getConditionType()) {
		// Class condition
		case CLASS_CONDITION: {
			String styleClass = condition.getValue();
			return ce.isStyleClass(styleClass);
		}

		// Pseudo-class condition
		case PSEUDO_CLASS_CONDITION: {
			String pseudoClass = condition.getValue();
			if (pseudoClass == null || pseudoClass.length() == 0) {
				return false;
			}
			byte pc = 0;
			switch (pseudoClass.charAt(0)) {
			case 'C':
			case 'c':
				if (pseudoClass.equalsIgnoreCase("checked")) {
					return isChecked(ce);
				}
				break;
			case 'D':
			case 'd':
				if (pseudoClass.equalsIgnoreCase("defined")) {
					return isDefined(ce);
				}
				break;
			case 'F':
			case 'f':
				if (pseudoClass.equalsIgnoreCase("first")) {
					pc = CSSElement.PC_FIRST;
				} else if (pseudoClass.equalsIgnoreCase("first-child")) {
					pc = CSSElement.PC_FIRST_CHILD;
				}
				break;
			case 'L':
			case 'l':
				if (pseudoClass.equalsIgnoreCase("link")) {
					pc = CSSElement.PC_LINK;
				} else if (pseudoClass.equalsIgnoreCase("left")) {
					pc = CSSElement.PC_LEFT;
				}
				break;
			case 'R':
			case 'r':
				if (pseudoClass.equalsIgnoreCase("right")) {
					pc = CSSElement.PC_RIGHT;
				}
				else if (pseudoClass.equalsIgnoreCase("root")) {
					pc = CSSElement.PC_ROOT;
				}
				break;
			case 'S':
			case 's':
				if (pseudoClass.equalsIgnoreCase("scope")) {
					// 2026-07-21: @scope is unsupported, so always treat :scope
					// as equivalent to :root (a simplification of CSS Selectors 4:
					// the root element is the default scope root when no other
					// scope root is specified in the stylesheet). When implementing
					// @scope, replace this simplification with scope root tracking
					// on elementStack.
					pc = CSSElement.PC_ROOT;
				}
				break;
			}
			return ce.isPseudoClass(pc);
		}

		// ID condition
		case ID_CONDITION: {
			String id = condition.getValue();
			return ce.isId(id);
		}

		case ATTRIBUTE_CONDITION, ONE_OF_ATTRIBUTE_CONDITION, BEGIN_HYPHEN_ATTRIBUTE_CONDITION,
				PREFIX_ATTRIBUTE_CONDITION, SUFFIX_ATTRIBUTE_CONDITION, SUBSTRING_ATTRIBUTE_CONDITION: {
			if (ce.atts == null) {
				return false;
			}
			final AttributeCondition attr = (AttributeCondition) condition;
			return attr.matches(ce.atts.getValue(attr.getLocalName(ce.htmlElement)), ce.htmlElement);
		}

		// Language condition
		case LANG_CONDITION:
			return langMatches(ce.langTag, condition.getValue());

		// Directionality condition (:dir())
		case DIR_CONDITION: {
			String value = condition.getValue();
			// 2026-12-24: without a dir attribute on the element or above it the direction is ltr, as in Chrome
			// (:dir(ltr) held nowhere in such a document, and :not(:dir(ltr)) everywhere)
			return value.equalsIgnoreCase(ce.dir != null ? ce.dir : "ltr");
		}

		// An+B condition (:nth-child() / :nth-of-type())
		case NTH_CHILD_CONDITION: {
			NthCondition nth = (NthCondition) condition;
			return nth.matches(ce.childIndex);
		}
		case NTH_OF_TYPE_CONDITION: {
			NthCondition nth = (NthCondition) condition;
			return nth.matches(ce.typeIndex);
		}

		// Pseudo-classes counted from the end (consult SelectorFacts collected by STRUCTURE_SCAN).
		// If facts itself or the scan result for the element is missing
		// (STRUCTURE_SCAN did not run, i.e., processing.pass-count<2),
		// treat them as non-matching, like unsupported selectors.
		case LAST_CHILD_CONDITION:
			return facts != null && facts.isLastChild(ce.elementKey);
		case ONLY_CHILD_CONDITION:
			// An element satisfying both :first-child (existing PC_FIRST_CHILD,
			// already determined at its start) and :last-child (STRUCTURE_SCAN)
			return ce.isPseudoClass(CSSElement.PC_FIRST_CHILD) && facts != null && facts.isLastChild(ce.elementKey);
		case EMPTY_CONDITION:
			// One pass knows closed siblings and, by lookahead, the element itself (2026-12-19, euronews.com:
			// an empty fixed gallery covered every page until its :empty rule hid it).
			return facts != null && facts.isEmpty(ce.elementKey) || ce.isClosedEmpty() || ce.isKnownEmpty();
		case LAST_OF_TYPE_CONDITION:
			return facts != null && facts.isLastOfType(ce.elementKey);
		case ONLY_OF_TYPE_CONDITION:
			// An element satisfying both the equivalent of :first-of-type
			// (existing siblingPosition(ce,true)==1) and :last-of-type (STRUCTURE_SCAN)
			return ce.typeIndex == 1 && facts != null && facts.isLastOfType(ce.elementKey);
		case NTH_LAST_CHILD_CONDITION: {
			if (facts == null) {
				return false;
			}
			int position = facts.getPositionFromEnd(ce.elementKey);
			return position >= 1 && ((NthCondition) condition).matches(position);
		}
		case NTH_LAST_OF_TYPE_CONDITION: {
			if (facts == null) {
				return false;
			}
			int position = facts.getTypePositionFromEnd(ce.elementKey);
			return position >= 1 && ((NthCondition) condition).matches(position);
		}

		// :has() (multiple arguments allowed, ORed). Only consult results accumulated
		// by recordHasFacts, called from StyleContext.merge.
		case HAS_CONDITION:
			return hasMatch(ce, condition, facts);

		// The subject of a relative :has() argument: offer the element to recordRelativeSubjects, never match.
		case HAS_ANCHOR_CONDITION:
			if (facts != null) {
				facts.offerHasSubject(ce);
			}
			return false;

		// :not pseudo-class condition (supports descendant, child, adjacent sibling, and general sibling
		// combinators in arguments). Passing path directly to matchesFromPath evaluates upward
		// through ancestors from the element attached to :not() (=the end of path). On 2026-07-19,
		// support expanded from adjacent/general sibling combinators only (evaluateSiblingChain)
		// to descendant/child combinators too (unified in matchesFromPath).
		case NOT_CONDITION: {
			for (Selector selector : ((SelectorListCondition) condition).getSelectors()) {
				if (matchesFromPath(selector, path, facts)) {
					return false;
				}
			}
			return true;
		}

		// :is pseudo-class condition (specificity is the maximum in the argument list). ConditionType
		// distinguishes it from :where(), but matching is identical, so combine the cases.
		case IS_CONDITION:
		case WHERE_CONDITION: {
			for (Selector selector : ((SelectorListCondition) condition).getSelectors()) {
				if (matchesFromPath(selector, path, facts)) {
					return true;
				}
			}
			return false;
		}

		// Treat unsupported conditions as non-matching without stopping conversion.
		default:
			LOG.warning("未対応のセレクタ条件です: " + condition.getConditionType() + " " + condition);
			return false;
		}
	}

}

/**
 * Comparator for sorting rules by specificity.
 *
 * @author MIYABE Tatsuhiko
 */
class RuleComparator implements Comparator<Object> {
	/**
	 * Returns an instance of this class.
	 */
	public static final RuleComparator INSTANCE = new RuleComparator();

	private RuleComparator() {
		// singleton
	}

	/**
	 * Compare first by ascending cascade origin (USER_AGENT &lt; AUTHOR), then
	 * by cascade layer source order (unlayered {@link Rule#NO_LAYER} always has
	 * highest priority; among layers, later ones take precedence),
	 * then by ascending specificity within a layer, and finally by stylesheet
	 * source order for equal specificity (CSS Cascading and Inheritance:
	 * origin/importance → layer → specificity → order。2026-07-21、
	 * The layer step was added for CSS Cascade Layers. Layer priority
	 * reversal for important is unsupported; see {@link Rule#getLayer()}).
	 */
	public int compare(Object o1, Object o2) {
		return compare((Rule) o1, (Rule) o2, false);
	}

	/**
	 * Compares with <b>reversed layer order</b> if {@code important} is true
	 * (added on 2026-08-03).
	 *
	 * <p>
	 * In CSS Cascade 5, precedence among {@code !important} declarations is
	 * <b>the reverse of normal order</b>: unlayered declarations are <b>weakest</b>,
	 * and <b>earlier layers</b> are stronger. Chrome, Firefox, and Safari all follow
	 * the specification (confirmed on 2026-08-03).
	 * </p>
	 */
	static int compare(final Rule rule1, final Rule rule2, final boolean important) {
		int origin = rule1.getOrigin().compareTo(rule2.getOrigin());
		if (origin != 0) {
			return origin;
		}
		int layer = Integer.compare(rule1.getLayer(), rule2.getLayer());
		if (layer != 0) {
			return important ? -layer : layer;
		}
		int specificity = rule1.getSpecificity().compareTo(rule2.getSpecificity());
		if (specificity != 0) {
			return specificity;
		}
		return Integer.compare(rule1.getOrder(), rule2.getOrder());
	}

	/** Comparator for {@code !important} declarations (reverses layer order). */
	static final Comparator<Object> IMPORTANT = new Comparator<Object>() {
		public int compare(final Object o1, final Object o2) {
			return RuleComparator.compare((Rule) o1, (Rule) o2, true);
		}
	};

}
