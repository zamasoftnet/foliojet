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
import com.helger.css.decl.CSSStyleRule;
import com.helger.css.decl.CascadingStyleSheet;
import com.helger.css.decl.ICSSSelectorMember;
import com.helger.css.reader.CSSReader;
import com.helger.css.writer.CSSWriterSettings;

import net.zamasoft.foliojet.css.parser.SelectorConverter;
import net.zamasoft.foliojet.css.selector.AttributeCondition;
import net.zamasoft.foliojet.css.selector.ElementSelector;
import net.zamasoft.foliojet.css.token.Tokens;

/**
 * Attribute selectors in the page's SVG paint rules (2026-12-07, round 19, WTO: an organization chart's grey
 * connector was filled as a black wedge). Batik still handles combinators and the cascade; only substring
 * conditions it cannot parse become presence tests with the same specificity. No style attribute is changed.
 */
final class SVGAttributeSelectors {
	private static final Pattern SIMPLE = Pattern.compile("[-_a-zA-Z0-9.#*>\\s]+");
	private static final Pattern NAME = Pattern.compile("[-_a-zA-Z][-_a-zA-Z0-9]*");
	private static final CSSWriterSettings WRITER = new CSSWriterSettings();

	private final List<Element> elements = new ArrayList<Element>();
	private final Map<String, String> markers = new HashMap<String, String>();
	private final String prefix;

	SVGAttributeSelectors(final Document doc, final String authorCss) {
		final StringBuilder used = new StringBuilder(authorCss);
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
		while (names.contains(candidate)) {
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
		for (final CSSSelector selector : rule.getAllSelectors()) {
			for (final ICSSSelectorMember member : selector.getAllMembers()) {
				if (member instanceof CSSSelectorAttribute attr) {
					if (!NAME.matcher(attr.getAttrName()).matches() || attr.getNamespacePrefix() != null
							|| attr.getCaseSensitivityFlag() != null) {
						return false;
					}
				} else if (!SIMPLE.matcher(member.getAsCSSString(WRITER, 0)).matches()) {
					return false;
				}
			}
		}
		return true;
	}

	private static CSSStyleRule parse(final String text) {
		final CascadingStyleSheet sheet = CSSReader.readFromStringReader(text + "{}", DeclarationParser.settings());
		return sheet != null && sheet.getRuleCount() == 1 && sheet.getRuleAtIndex(0) instanceof CSSStyleRule rule
				? rule : null;
	}

	String rewrite(final String text) {
		if (text.indexOf('[') < 0) {
			return text;
		}
		final CSSStyleRule rule = parse(text);
		if (rule == null) {
			throw new IllegalArgumentException("Invalid collected SVG selector: " + text);
		}
		final List<String> selectors = new ArrayList<String>();
		for (final CSSSelector selector : rule.getAllSelectors()) {
			final StringBuilder out = new StringBuilder();
			for (final ICSSSelectorMember member : selector.getAllMembers()) {
				final String part = member.getAsCSSString(WRITER, 0);
				if (member instanceof CSSSelectorAttribute attr && attr.getOperator() != null
						&& switch (attr.getOperator()) {
						case BEGINMATCH, ENDMATCH, CONTAINSMATCH -> true;
						default -> false;
						}) {
					out.append('[').append(this.markers.computeIfAbsent(part, key -> marker(attr))).append(']');
				} else {
					out.append(part);
				}
			}
			selectors.add(out.toString());
		}
		return String.join(",", selectors);
	}

	private String marker(final CSSSelectorAttribute attr) {
		final CSSSelector simple = new CSSSelector();
		simple.addMember(attr);
		final ElementSelector selector = (ElementSelector) SelectorConverter.convertList(List.of(simple)).get(0);
		final AttributeCondition condition = (AttributeCondition) selector.getConditions().get(0);
		final String name = this.prefix + this.markers.size();
		for (final Element e : this.elements) {
			if (e.hasAttributeNS(null, condition.getLocalName())
					&& condition.matchesSubstring(e.getAttributeNS(null, condition.getLocalName()))) {
				e.setAttributeNS(null, name, "1");
			}
		}
		return name;
	}
}
