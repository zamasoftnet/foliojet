package net.zamasoft.foliojet.css;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.helger.css.decl.CSSSelector;
import com.helger.css.decl.CSSSelectorAttribute;
import com.helger.css.decl.CSSSelectorSimpleMember;
import com.helger.css.decl.CSSStyleRule;
import com.helger.css.decl.CascadingStyleSheet;
import com.helger.css.decl.ECSSSelectorCombinator;
import com.helger.css.decl.ICSSSelectorMember;
import com.helger.css.reader.CSSReader;
import com.helger.css.writer.CSSWriterSettings;

import net.zamasoft.foliojet.css.parser.SelectorConverter;
import net.zamasoft.foliojet.css.selector.AttributeCondition;
import net.zamasoft.foliojet.css.token.Tokens;

/**
 * Attribute selectors in the page's SVG paint rules (2026-12-07, round 19, WTO: an organization chart's grey
 * connector was filled as a black wedge). Batik still handles combinators and the cascade; attribute
 * conditions become presence tests of equal specificity, using the same comparison as the host cascade. No style attribute is changed.
 * So do :not(), :is() and :where() of compounds (2026-12-25), which count as one class whatever they hold, and
 * classes whose names Batik's parser does not read ({@code .fill-\[\#0a0\]}, {@code .dark\:fill-white}, names that are
 * not ASCII; 2026-12-25: what Tailwind colours was drawn black).
 */
final class SVGAttributeSelectors {
	private static final Pattern SIMPLE = Pattern.compile("[-_a-zA-Z0-9.#*>\\s]+");
	private static final Pattern NAME = Pattern.compile("[-_a-zA-Z][-_a-zA-Z0-9]*");
	private static final CSSWriterSettings WRITER = new CSSWriterSettings();

	private final List<Element> elements = new ArrayList<Element>();
	private final Map<String, String> markers = new HashMap<String, String>();
	private final String prefix;

	/** @param authorNames the selectors of the page's rules, their escapes read */
	SVGAttributeSelectors(final Document doc, final String authorNames) {
		final StringBuilder used = new StringBuilder();
		final NodeList nodes = doc.getElementsByTagNameNS("*", "*");
		for (int i = 0; i < nodes.getLength(); ++i) {
			final Element e = (Element) nodes.item(i);
			this.elements.add(e);
			for (int j = 0; j < e.getAttributes().getLength(); ++j) {
				used.append(' ').append(e.getAttributes().item(j).getNodeName());
			}
			if ("style".equals(e.getLocalName())) {
				used.append(' ').append(e.getTextContent());
			}
		}
		// Do not introduce an attribute named by the document or any of its style rules, even escaped.
		final String names = Tokens.unescape(used.toString());
		String candidate = "data-copper-svg-match-";
		while (names.contains(candidate) || authorNames.contains(candidate)) {
			candidate += "x-";
		}
		this.prefix = candidate;
	}

	static boolean accepts(final String text) {
		if (SIMPLE.matcher(text).matches()) {
			return true;
		}
		final CSSStyleRule rule = parse(text);
		if (rule == null) {
			return false;
		}
		return accepts(rule.getAllSelectors(), false);
	}

	private static boolean accepts(final List<CSSSelector> selectors, final boolean nested) {
		for (final CSSSelector selector : selectors) {
			for (final ICSSSelectorMember member : selector.getAllMembers()) {
				if (member instanceof CSSSelectorAttribute attr) {
					if (!NAME.matcher(attr.getAttrName()).matches() || attr.getNamespacePrefix() != null) {
						return false;
					}
				} else if (SVGHostSelectors.nested(member) != null) {
					if (!accepts(SVGHostSelectors.nested(member), true)) {
						return false;
					}
				} else if (nested && member instanceof ECSSSelectorCombinator
						|| !(member instanceof CSSSelectorSimpleMember simple && simple.isClass())
								&& !SIMPLE.matcher(member.getAsCSSString(WRITER, 0)).matches()) {
					return false;
				}
			}
		}
		return true;
	}

	static CSSStyleRule parse(final String text) {
		final CascadingStyleSheet sheet = CSSReader.readFromStringReader(text + "{}", DeclarationParser.settings());
		return sheet != null && sheet.getRuleCount() == 1 && sheet.getRuleAtIndex(0) instanceof CSSStyleRule rule
				? rule : null;
	}

	/** Whether {@link #rewrite} has anything to do in {@code selectors}. */
	static boolean applies(final String selectors) {
		for (int i = 0; i < selectors.length(); ++i) {
			final char c = selectors.charAt(i);
			if (c == '[' || c == ':' || c == '\\') {
				return true;
			}
		}
		return false;
	}

	/**
	 * @param text   a selector list
	 * @param parsed the rules of the selector lists seen so far, which most svgs of a page share
	 */
	String rewrite(final String text, final Map<String, CSSStyleRule> parsed) {
		if (!applies(text)) {
			return text;
		}
		final CSSStyleRule rule = parsed.computeIfAbsent(text, SVGAttributeSelectors::parse);
		if (rule == null) {
			throw new IllegalArgumentException("Invalid collected SVG selector: " + text);
		}
		final List<String> selectors = new ArrayList<String>();
		for (final CSSSelector selector : rule.getAllSelectors()) {
			final StringBuilder out = new StringBuilder();
			for (final ICSSSelectorMember member : selector.getAllMembers()) {
				final String part = member.getAsCSSString(WRITER, 0);
				if (member instanceof CSSSelectorAttribute || SVGHostSelectors.nested(member) != null
						|| !SIMPLE.matcher(part).matches()) {
					out.append('[').append(this.markers.computeIfAbsent(part, key -> marker(member))).append(']');
				} else {
					out.append(part);
				}
			}
			selectors.add(out.toString());
		}
		return String.join(",", selectors);
	}

	private String marker(final ICSSSelectorMember member) {
		final boolean any = member instanceof CSSSelectorAttribute attr && SVGHostSelectors.LOST.equals(attr.getAttrName());
		final List<ICSSSelectorMember> compound = List.of(member);
		final String name = this.prefix + this.markers.size();
		for (final Element e : this.elements) {
			if (any || SVGHostSelectors.matches(compound, subject(e))) {
				e.setAttributeNS(null, name, "1");
			}
		}
		return name;
	}

	private static SVGHostSelectors.Subject subject(final Element e) {
		return new SVGHostSelectors.Subject() {
			@Override
			public boolean isType(final String name) {
				return name.equalsIgnoreCase(e.getLocalName());
			}

			@Override
			public boolean isId(final String id) {
				return id.equals(e.getAttributeNS(null, "id"));
			}

			@Override
			public boolean isStyleClass(final String name) {
				return List.of(e.getAttributeNS(null, "class").trim().split("\\s+")).contains(name);
			}

			@Override
			public boolean matches(final AttributeCondition condition) {
				return e.hasAttributeNS(null, condition.getLocalName())
						&& condition.matches(e.getAttributeNS(null, condition.getLocalName()), false);
			}
		};
	}
}
