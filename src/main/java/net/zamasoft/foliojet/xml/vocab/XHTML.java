package net.zamasoft.foliojet.xml.vocab;

import net.zamasoft.foliojet.xml.AttributeNode;
import net.zamasoft.foliojet.xml.ElementNode;

/**
 * @author MIYABE Tatsuhiko
 * @version $Id: XHTML.java 1587 2019-06-10 01:42:25Z miyabe $
 */
public final class XHTML {
	private XHTML() {
		// unused
	}

	public static final String PREFIX = "html";

	public static final String URI = "http://www.w3.org/1999/xhtml";

	/** Fold only ASCII A-Z for HTML attribute names and ASCII-insensitive selector values. */
	public static String asciiLowerCase(final String text) {
		char[] folded = null;
		for (int i = 0; i < text.length(); i++) {
			final char c = text.charAt(i);
			if (c >= 'A' && c <= 'Z') {
				if (folded == null) {
					folded = text.toCharArray();
				}
				folded[i] = (char) (c + ('a' - 'A'));
			}
		}
		return folded == null ? text : new String(folded);
	}

	/** Root. */
	public static final ElementNode HTML_ELEM = new ElementNode(URI, PREFIX, "html");

	/** Document style. (SPEC CSS2 2.1) */
	public static final ElementNode STYLE_ELEM = new ElementNode(URI, PREFIX, "style");

	/** Title. */
	public static final ElementNode TITLE_ELEM = new ElementNode(URI, PREFIX, "title");

	/** Metadata. */
	public static final ElementNode META_ELEM = new ElementNode(URI, PREFIX, "meta");

	/** Document contents. */
	public static final ElementNode BODY_ELEM = new ElementNode(URI, PREFIX, "body");

	/** Element for changing the base URI. */
	public static final ElementNode BASE_ELEM = new ElementNode(URI, PREFIX, "base");

	/** Element for links. (SPEC ASSX1.0) */
	public static final ElementNode LINK_ELEM = new ElementNode(URI, PREFIX, "link");

	/** Anchor element. */
	public static final ElementNode A_ELEM = new ElementNode(URI, PREFIX, "a");

	public static final ElementNode OL_ELEM = new ElementNode(XHTML.URI, XHTML.PREFIX, "ol");

	public static final ElementNode UL_ELEM = new ElementNode(XHTML.URI, XHTML.PREFIX, "ul");

	public static final ElementNode LI_ELEM = new ElementNode(XHTML.URI, XHTML.PREFIX, "li");

	public static final ElementNode SPAN_ELEM = new ElementNode(XHTML.URI, XHTML.PREFIX, "span");

	public static final ElementNode H1_ELEM = new ElementNode(XHTML.URI, XHTML.PREFIX, "h1");

	public static final ElementNode H2_ELEM = new ElementNode(XHTML.URI, XHTML.PREFIX, "h2");

	public static final ElementNode H3_ELEM = new ElementNode(XHTML.URI, XHTML.PREFIX, "h3");

	public static final ElementNode H4_ELEM = new ElementNode(XHTML.URI, XHTML.PREFIX, "h4");

	public static final ElementNode H5_ELEM = new ElementNode(XHTML.URI, XHTML.PREFIX, "h5");

	public static final ElementNode H6_ELEM = new ElementNode(XHTML.URI, XHTML.PREFIX, "h6");

	public static final ElementNode BR_ELEM = new ElementNode(XHTML.URI, XHTML.PREFIX, "br");

	/** Attribute for ID selectors. */
	public static final AttributeNode ID_ATTR = new AttributeNode("id");

	/** Attribute for class selectors. */
	public static final AttributeNode CLASS_ATTR = new AttributeNode("class");

	/**
	 * ASCII whitespace of the HTML Standard (space, tab, line feed, form feed, carriage return), which separates the
	 * tokens of <code>class</code>, of an attribute matched with <code>~=</code> and the URL and descriptor of a
	 * <code>srcset</code> candidate (2026-12-01). Only the space separated them, so a class attribute written over
	 * several lines (Stripe's templates) matched no class rule.
	 */
	public static final String ASCII_WHITESPACE = " \t\n\f\r";

	/** Whether {@code c} is {@link #ASCII_WHITESPACE}. */
	public static boolean isAsciiWhitespace(final char c) {
		return ASCII_WHITESPACE.indexOf(c) != -1;
	}

	/** The index of the first {@link #ASCII_WHITESPACE} in {@code s}, or -1. */
	public static int indexOfAsciiWhitespace(final String s) {
		for (int i = 0; i < s.length(); ++i) {
			if (isAsciiWhitespace(s.charAt(i))) {
				return i;
			}
		}
		return -1;
	}

	/** Attribute for inline styles. */
	public static final AttributeNode STYLE_ATTR = new AttributeNode("style");

	/** Attribute for language selectors. */
	public static final AttributeNode LANG_ATTR = new AttributeNode("lang");

	/** Attribute for the :dir() selector. */
	public static final AttributeNode DIR_ATTR = new AttributeNode("dir");

	/** Table column span attribute. */
	public static final AttributeNode SPAN_ATTR = new AttributeNode("span");

	/** Table cell row span attribute. */
	public static final AttributeNode COLSPAN_ATTR = new AttributeNode("colspan");

	/** Table column column span attribute. */
	public static final AttributeNode ROWSPAN_ATTR = new AttributeNode("rowspan");

	public static final AttributeNode HREF_ATTR = new AttributeNode("href");

	public static final AttributeNode NAME_ATTR = new AttributeNode("name");

	/** Image map reference. */
	public static final AttributeNode USEMAP_ATTR = new AttributeNode("usemap");

	/**
	 * Gets attribute values such as {@code class} and {@code style}.
	 *
	 * <p>
	 * <b>Attributes of elements within foreign content such as SVG/MathML are not in the
	 * XHTML namespace</b>: per HTML5 parsing rules, attributes other than {@code xlink:}/{@code xml:}
	 * remain unqualified (discovered on 2026-08-06 while investigating broken inline SVG sizing
	 * in the full-scale corpus). If not found in the XHTML namespace, also try the unqualified
	 * name (qName), preventing {@code class}/{@code style}/{@code width}/{@code height} and similar
	 * SVG element attributes from being missed and thus ignored by CSS.
	 * </p>
	 */
	public static String getAttr(org.xml.sax.Attributes atts, String localName) {
		String value = atts.getValue(URI, localName);
		if (value == null) {
			value = atts.getValue(localName);
		}
		return value;
	}
}