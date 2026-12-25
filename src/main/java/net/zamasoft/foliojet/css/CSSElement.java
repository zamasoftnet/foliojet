package net.zamasoft.foliojet.css;

import java.util.Locale;

import org.xml.sax.Attributes;

import net.zamasoft.foliojet.css.selector.Condition;

/**
 * Information about a CSS element.
 *
 * <p>
 * Implements the read contract {@link StructureElement} (2026-07-24)
 * for consumers after layout (Tagged PDF, annotations, and string-set).
 * The contract is shared with the frozen source replay result ({@code StructureToken});
 * {@code Params.element} stores this interface type.
 * </p>
 *
 * @author MIYABE Tatsuhiko
 */
public class CSSElement implements StructureElement {
	public static final byte PC_FIRST = 1;
	public static final byte PC_LEFT = 2;
	public static final byte PC_RIGHT = 3;
	public static final byte PC_EVEN = 4;
	public static final byte PC_ODD = 5;
	public static final byte PC_FIRST_CHILD = 6;
	public static final byte PC_LINK = 7;
	public static final byte PC_ROOT = 8;

	/**
	 * The first at-page page for left-bound duplex printing.
	 */
	public static final CSSElement PAGE_FIRST_RIGHT = new CSSElement(new byte[] { PC_FIRST, PC_RIGHT, PC_ODD });

	/**
	 * A left at-page page for left binding.
	 */
	public static final CSSElement PAGE_LEFT_EVEN = new CSSElement(new byte[] { PC_LEFT, PC_EVEN });

	/**
	 * A right at-page page for left binding.
	 */
	public static final CSSElement PAGE_RIGHT_ODD = new CSSElement(new byte[] { PC_RIGHT, PC_ODD });

	/**
	 * The first at-page page for right-bound duplex printing.
	 */
	public static final CSSElement PAGE_FIRST_LEFT = new CSSElement(new byte[] { PC_FIRST, PC_LEFT, PC_ODD });

	/**
	 * A left at-page page for right binding.
	 */
	public static final CSSElement PAGE_LEFT_ODD = new CSSElement(new byte[] { PC_LEFT, PC_ODD });

	/**
	 * A right at-page page for right binding.
	 */
	public static final CSSElement PAGE_RIGHT_EVEN = new CSSElement(new byte[] { PC_RIGHT, PC_EVEN });

	/**
	 * The first at-page page for simplex printing.
	 */
	public static final CSSElement PAGE_SINGLE_FIRST = new CSSElement(new byte[] { PC_FIRST });

	/**
	 * An at-page page for simplex printing.
	 */
	public static final CSSElement PAGE_SINGLE = new CSSElement((byte[]) null);

	/**
	 * The at-page first-line pseudo-element.
	 */
	public static final CSSElement FIRST_LINE = new CSSElement("first-line");

	/**
	 * The at-page first-letter pseudo-element.
	 */
	public static final CSSElement FIRST_LETTER = new CSSElement("first-letter");

	/**
	 * The at-page before pseudo-element.
	 */
	public static final CSSElement BEFORE = new CSSElement("before");

	/**
	 * The at-page after pseudo-element.
	 */
	public static final CSSElement AFTER = new CSSElement("after");

	/**
	 * The {@code ::marker} pseudo-element (added on 2026-07-21, CSS Lists).
	 * Used to resolve the cascade for a limited set of properties such as {@code color}/{@code font-*}
	 * on the list marker (list-item) itself. Uses the same mechanism as BEFORE/AFTER:
	 * a synthetic CSSElement with atts=null.
	 */
	public static final CSSElement MARKER = new CSSElement("marker");

	/**
	 * The {@code ::footnote-call} pseudo-element (footnotes, 2026-07-31). The number marker
	 * that remains at the call site. Synthesized by StyleEventMachine.
	 */
	public static final CSSElement FOOTNOTE_CALL = new CSSElement("footnote-call");

	/**
	 * The {@code ::footnote-marker} pseudo-element (footnotes). The number at the start of the footnote body.
	 * Synthesized by StyleEventMachine.
	 */
	public static final CSSElement FOOTNOTE_MARKER = new CSSElement("footnote-marker");

	/**
	 * The {@code ::placeholder} pseudo-element of an input (2026-11-28). Resolved like MARKER for a field that shows its
	 * placeholder; its declarations style the field's ::after, which shows the placeholder (StyleEventMachine).
	 */
	public static final CSSElement PLACEHOLDER = new CSSElement("placeholder");

	/**
	 * An anonymous element.
	 */
	public static final CSSElement ANON = new CSSElement((String)null);
	public static final CSSElement ANON_TABLE = new CSSElement("table");
	public static final CSSElement ANON_TBODY = new CSSElement("tbody");
	public static final CSSElement ANON_TR = new CSSElement("tr");
	public static final CSSElement ANON_TD = new CSSElement("td");

	/**
	 * The anonymous element of the box that holds an emphasis mark ({@code text-emphasis}) over one character
	 * (StyleEventMachine). Like {@link #ANON}, but its own singleton so that output can tell the mark from the text
	 * (the run kind of Paged SVG).
	 */
	public static final CSSElement ANON_EMPHASIS_MARK = new CSSElement((String)null);

	/** An XML/HTML element. */
	public final String uri, lName;

	/** The ID corresponding to a CSS ID selector. */
	public final String id;

	/** All classes corresponding to CSS class selectors. */
	public final String[] styleClasses;

	/** CSS pseudo-classes. */
	public final byte[] pseudoClasses;

	/** The language. */
	public final Locale lang;

	/**
	 * The language that {@code :lang()} compares (2026-12-24): the nearest {@code lang} attribute as it is written
	 * when that is a well-formed language tag, empty when it is not (such an element matches no {@code :lang()}, as
	 * in Chrome), null without one. {@link #lang} is Java's reading of it, which renames ({@code iw} to {@code he},
	 * {@code zh-cmn-Hans} to {@code cmn-Hans}) and accepts what is not a tag: {@code :lang(iw)} did not hold on
	 * {@code lang="iw"}, and {@code :lang(en)} held on {@code lang=" en-GB "}. Set by CSSProcessor.
	 */
	String langTag;

	private static final java.util.regex.Pattern LANGUAGE_TAG = java.util.regex.Pattern
			.compile("[A-Za-z]{1,8}(-[A-Za-z0-9]{1,8})*");

	/** The value of {@link #langTag} for an element with a language attribute. */
	static String languageTag(final String attribute) {
		return LANGUAGE_TAG.matcher(attribute).matches() ? attribute : "";
	}

	/**
	 * Directionality for :dir() ("ltr" / "rtl" / null=unspecified). Inherited through
	 * the document tree from the dir attribute. Determining the first strong directional character
	 * for dir="auto" requires lookahead, so it is outside the 1P policy and falls through to the inherited value.
	 */
	public final String dir;

	/** XML/HTML attributes. */
	public final Attributes atts;

	/** Whether HTML attribute selector rules apply to this element, including when visited as a sibling. */
	boolean htmlElement;

	/**
	 * Whether class and id selectors ignore case: in quirks mode only, as in browsers (2026-12-09, real-site round 28,
	 * ptable.com: {@code .Series > *} matched {@code class="series"} around the table and made it a flex box, the
	 * periodic table collapsed into one row). Set by CSSProcessor from the DOCTYPE.
	 */
	boolean quirks = false;

	/** Whether this element has the given id (see {@link #quirks}). */
	public boolean isId(final String id) {
		return this.quirks ? id.equalsIgnoreCase(this.id) : id.equals(this.id);
	}

	/**
	 * The preceding sibling, null for the first child. The chain is cut about {@link Siblings#KEPT} siblings back
	 * ({@link Siblings#keepBounded}, 2026-10-11): until then the closed siblings of every open element stayed, the
	 * attributes included, however many there were.
	 */
	CSSElement precedingElement;

	/**
	 * The one-based position among the siblings and among the siblings of the same element type, for
	 * {@code :nth-child()} and {@code :nth-of-type()} (2026-10-11: they were counted by walking the chain back to the
	 * first child each time, the square of the siblings).
	 */
	final int childIndex, typeIndex;

	/** The siblings this element is one of (the children of its parent), null for pseudo and synthetic elements. */
	final Siblings siblings;

	/**
	 * The {@code :has()} conditions found true for this element in a single-pass conversion (2026-10-11): they go
	 * with the element, so they are dropped when it can no longer be matched. Passes that carry them over keep them
	 * in {@code SelectorFacts} by element key.
	 */
	Condition[] hasMatches;

	/**
	 * A {@code container-type: inline-size} query container: its {@code container-name} and the sizes its queries
	 * and container units read (pt): its inline size estimated from the styles ({@code ContainerSizeEstimate},
	 * {@code NaN} if not known), the one its units stand for (that of an ancestor if its own is not known), and the font
	 * sizes em and rem stand for, its own and the root's, as in Chrome.
	 */
	public record QueryContainer(String[] names, double inline, double unitInline, double em, double rem) {
	}

	/**
	 * Set when this element is a query container, as its style is resolved and before its descendants are styled
	 * (2026-10-11; until then a table of the whole document by element key, kept across passes).
	 */
	private QueryContainer queryContainer;

	/** The position in the document. */
	public final int charOffset;

	/**
	 * A sequence number in document order (zero-based, stable across passes such as STRUCTURE_SCAN/LAYOUT,
	 * because the same input receives numbers in the same traversal order).
	 * Used as a stable key for features that cache matching results across passes,
	 * such as {@code :has()} with two passes or more and {@code :last-child} (see {@code SelectorFacts}).
	 * Not assigned to pseudo-elements (remains -1, since only actual DOM elements are eligible).
	 * This dedicated counter is used instead of charOffset (the byte position in the source)
	 * because charOffset becomes -1 on paths without a locator and may collide.
	 */
	public final long elementKey;

	/**
	 * Whether the element had content, known once it closed (2026-11-26): while it is open, the content count of the
	 * document when it opened; {@link #CLOSED_EMPTY} or {@link #CLOSED_WITH_CONTENT} once it closed (see
	 * {@link #opened(long, boolean)}). With one pass, {@code :empty} of a closed element (a preceding sibling) is then known:
	 * {@code #overlay:not(:empty) + main{display:none}} hid the National Diet Library's whole page.
	 */
	private long content;
	private boolean knownEmpty;

	private static final long CLOSED_EMPTY = -1, CLOSED_WITH_CONTENT = -2;

	/**
	 * Notes the document's content count (elements started and text seen, white space too, this element's own start
	 * included) when this element opened.
	 */
	void opened(final long count, final boolean knownEmpty) {
		this.content = count;
		this.knownEmpty = knownEmpty;
	}

	/** Whether lookahead found the end tag before any content, even while the element is still open. */
	public boolean isKnownEmpty() {
		return this.knownEmpty;
	}

	/** Notes the document's content count when this element closed: the same count means it had no content. */
	void closed(final long count) {
		if (this.content > 0) {
			this.content = count == this.content ? CLOSED_EMPTY : CLOSED_WITH_CONTENT;
		}
	}

	/**
	 * Whether the element closed with no element and no text in it, white space counting as text as in Chrome
	 * ({@code :empty} as the structure scan of two passes decides it). False while it is open.
	 */
	public boolean isClosedEmpty() {
		return this.content == CLOSED_EMPTY;
	}

	/**
	 * Whether the element opened and has not closed yet (2026-12-05): in one pass, what is in it is still to come when
	 * its own style is built.
	 */
	public boolean isOpen() {
		return this.content > 0;
	}

	/**
	 * Constructs an HTML element.
	 *
	 * @param uri
	 * @param lName
	 * @param id
	 * @param styleClasses
	 * @param pseudoClasses
	 * @param atts
	 * @param precedingElement
	 * @param charOffset
	 * @param elementKey       sequence number in document order (zero-based); -1 for pseudo-elements
	 */
	public CSSElement(String uri, String lName, String id, String[] styleClasses, byte[] pseudoClasses, Locale lang,
			String dir, Attributes atts, CSSElement precedingElement, int charOffset, long elementKey) {
		this(uri, lName, id, styleClasses, pseudoClasses, lang, dir, atts, precedingElement, charOffset, elementKey,
				null);
	}

	/**
	 * Constructs an element of a document, one of {@code siblings} (null for a synthetic element: its positions are
	 * then counted from {@code precedingElement} alone).
	 */
	CSSElement(String uri, String lName, String id, String[] styleClasses, byte[] pseudoClasses, Locale lang,
			String dir, Attributes atts, CSSElement precedingElement, int charOffset, long elementKey,
			Siblings siblings) {
		this.uri = uri;
		this.lName = lName;
		this.id = id;
		this.styleClasses = styleClasses;
		this.pseudoClasses = pseudoClasses;
		this.lang = lang;
		this.dir = dir;
		this.atts = atts;
		this.precedingElement = precedingElement;
		this.charOffset = charOffset;
		this.elementKey = elementKey;
		this.siblings = siblings;
		this.childIndex = precedingElement == null ? 1 : precedingElement.childIndex + 1;
		this.typeIndex = siblings == null ? 1 : siblings.nextTypeIndex(uri, lName);
	}

	/**
	 * Constructs a pseudo-element.
	 *
	 * @param pseudoElement
	 */
	private CSSElement(String pseudoElement) {
		this(null, pseudoElement, null, null, null, null, null, null, null, -1, -1);
	}

	/**
	 * Constructs a pseudo-class.
	 *
	 * @param pseudoClasses
	 */
	private CSSElement(byte[] pseudoClasses) {
		this(null, null, null, null, pseudoClasses, null, null, null, null, -1, -1);
	}

	@Override
	public long elementKey() {
		return this.elementKey;
	}

	@Override
	public String lName() {
		return this.lName;
	}

	@Override
	public String id() {
		return this.id;
	}

	@Override
	public Attributes atts() {
		return this.atts;
	}

	/**
	 * Returns true if this element has the given class.
	 *
	 * @param styleClass
	 * @return
	 */
	public boolean isStyleClass(String styleClass) {
		if (this.styleClasses != null) {
			for (int i = 0; i < this.styleClasses.length; ++i) {
				if (this.quirks ? styleClass.equalsIgnoreCase(this.styleClasses[i])
						: styleClass.equals(this.styleClasses[i])) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Returns true if this element has the given pseudo-class.
	 * 
	 * @param pseudoClass
	 * @return
	 */
	public boolean isPseudoClass(byte pseudoClass) {
		if (pseudoClass == 0) {
			return false;
		}
		if (this.pseudoClasses != null) {
			for (int i = 0; i < this.pseudoClasses.length; ++i) {
				if (pseudoClass == this.pseudoClasses[i]) {
					return true;
				}
			}
		}
		return false;
	}

	public boolean isPseudoElement() {
		return this.atts == null && this.lName != null;
	}

	/** Whether {@code hasCondition} was found true for this element (single pass, see {@link #hasMatches}). */
	boolean isHasMatch(final Condition hasCondition) {
		if (this.hasMatches != null) {
			for (final Condition c : this.hasMatches) {
				if (c == hasCondition) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Whether {@code test} holds with {@code conditions} taken as true for this element too (2026-12-05, the guess of
	 * {@code StyleContext} for an element still open); what was found before is kept as it was.
	 */
	boolean withHasMatches(final java.util.List<Condition> conditions, final java.util.function.BooleanSupplier test) {
		final Condition[] found = this.hasMatches;
		try {
			for (final Condition c : conditions) {
				this.setHasMatch(c);
			}
			return test.getAsBoolean();
		} finally {
			this.hasMatches = found;
		}
	}

	/** Records that {@code hasCondition} is true for this element; once true it stays true. */
	void setHasMatch(final Condition hasCondition) {
		if (this.hasMatches == null) {
			this.hasMatches = new Condition[] { hasCondition };
		} else if (!this.isHasMatch(hasCondition)) {
			this.hasMatches = java.util.Arrays.copyOf(this.hasMatches, this.hasMatches.length + 1);
			this.hasMatches[this.hasMatches.length - 1] = hasCondition;
		}
	}

	/** The query container this element is, or null. */
	public QueryContainer getQueryContainer() {
		return this.queryContainer;
	}

	public void setQueryContainer(final QueryContainer queryContainer) {
		this.queryContainer = queryContainer;
	}

	public String toString() {
		StringBuilder buff = new StringBuilder();
		buff.append(super.toString());
		buff.append("@uri='");
		buff.append(this.uri);
		buff.append("',lName='");
		buff.append(this.lName);
		buff.append("'");
		if (this.id != null) {
			buff.append(",id='");
			buff.append(this.id);
			buff.append("'");
		}
		if (this.pseudoClasses != null) {
			buff.append(",pseudoClasses='");
			for (int i = 0; i < this.pseudoClasses.length; ++i) {
				if (i > 0) {
					buff.append(",");
				}
				buff.append(this.pseudoClasses[i]);
			}
			buff.append("'");
		}
		if (this.styleClasses != null) {
			buff.append(",styleClasses='");
			for (int i = 0; i < this.styleClasses.length; ++i) {
				if (i > 0) {
					buff.append(",");
				}
				buff.append(this.styleClasses[i]);
			}
			buff.append("'");
		}
		if (this.lang != null) {
			buff.append(",lang='");
			buff.append(this.lang);
			buff.append("'");
		}
		if (this.precedingElement != null) {
			buff.append(",precedingElement='");
			buff.append(this.precedingElement.lName);
			buff.append("'");
		}
		if (this.atts != null && this.atts.getLength() > 0) {
			buff.append("[");
			for (int i = 0; i < this.atts.getLength(); ++i) {
				if (i > 0) {
					buff.append(",");
				}
				buff.append(this.atts.getLocalName(i));
				buff.append('=');
				buff.append(this.atts.getValue(i));
			}
			buff.append("]");
		}
		return buff.toString();
	}
}
