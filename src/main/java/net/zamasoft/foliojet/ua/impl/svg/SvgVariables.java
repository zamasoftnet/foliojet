package net.zamasoft.foliojet.ua.impl.svg;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * {@code var()} in an SVG's attributes and {@code style} attributes replaced with the values of the custom properties
 * (2026-12-05). Batik 1.19 does not know {@code var()}: it reported the value as invalid and drew the shape as if it
 * were not given, black for a fill. 17 of 589 pages of the real-site test drew icons and logos this way (Pico's logo:
 * {@code fill="var(--pico-logo-big-sparkle)"}), and the logo of DLMF, an external sprite whose colours are custom
 * properties of its own {@code :root}.
 * <p>
 * The custom properties are those of the {@code :root} and {@code svg} rules of the SVG's own style sheets, those a
 * {@code style} attribute declares (for the element and what is in it) and, for an inline SVG, those of the HTML
 * around it ({@code outer}). A value whose {@code var()} has no value and no fallback is invalid at computed-value
 * time: the attribute goes, the declaration goes, and the property inherits. Approximations: a custom property's own
 * {@code var()} is resolved where it is used, not where it is declared; {@code var()} in the SVG's style sheet rules
 * is left as written.
 * </p>
 */
public final class SvgVariables {
	private static final String SVG_NS = "http://www.w3.org/2000/svg";

	/** The depth of var() within custom properties' values followed (a cycle ends here, as invalid). */
	private static final int MAX_DEPTH = 16;

	private SvgVariables() {
		// static only
	}

	/**
	 * Resolves the document's {@code var()}.
	 *
	 * @param outer the custom properties around an inline SVG (name to value, null when not set), or null
	 */
	public static void resolve(final Document doc, final Function<String, String> outer) {
		final Element root = doc.getDocumentElement();
		if (root == null) {
			return;
		}
		final Map<String, String> rootScope = new HashMap<String, String>();
		final NodeList sheets = doc.getElementsByTagNameNS(SVG_NS, "style");
		for (int i = 0; i < sheets.getLength(); ++i) {
			rootRules(sheets.item(i).getTextContent(), rootScope);
		}
		// iterative: deep SVG (generated maps) must not exhaust the stack
		final ArrayDeque<Element> elements = new ArrayDeque<Element>();
		final ArrayDeque<Map<String, String>> scopes = new ArrayDeque<Map<String, String>>();
		elements.push(root);
		scopes.push(rootScope);
		while (!elements.isEmpty()) {
			final Element e = elements.pop();
			Map<String, String> scope = scopes.pop();
			final Attr style = e.getAttributeNodeNS(null, "style");
			if (style != null && style.getValue().contains("--")) {
				scope = new HashMap<String, String>(scope);
				declare(style.getValue(), scope);
			}
			resolveAttributes(e, scope, outer);
			for (Node child = e.getLastChild(); child != null; child = child.getPreviousSibling()) {
				if (child instanceof Element c) {
					elements.push(c);
					scopes.push(scope);
				}
			}
		}
	}

	private static void resolveAttributes(final Element e, final Map<String, String> scope,
			final Function<String, String> outer) {
		final Function<String, String> lookup = name -> {
			final String own = scope.get(name);
			return own != null || outer == null ? own : outer.apply(name);
		};
		final NamedNodeMap attrs = e.getAttributes();
		for (int i = attrs.getLength() - 1; i >= 0; --i) {
			final Attr attr = (Attr) attrs.item(i);
			final String name = attr.getLocalName() == null ? attr.getName() : attr.getLocalName();
			if (attr.getNamespaceURI() != null || name.startsWith("data-") || indexOfVar(attr.getValue(), 0) < 0) {
				continue;
			}
			if (name.equals("style")) {
				attr.setValue(resolveDeclarations(attr.getValue(), lookup));
				continue;
			}
			final String value = substitute(attr.getValue(), lookup, 0);
			if (value == null) {
				e.removeAttributeNode(attr);
			} else {
				attr.setValue(value);
			}
		}
	}

	/** The declarations with their var() resolved; one that does not resolve goes. Custom properties stay. */
	private static String resolveDeclarations(final String text, final Function<String, String> lookup) {
		final StringBuilder out = new StringBuilder();
		for (final String decl : SvgCompat.split(text)) {
			final int colon = decl.indexOf(':');
			String d = decl;
			if (colon > 0 && !decl.substring(0, colon).trim().startsWith("--") && indexOfVar(decl, colon) >= 0) {
				final String value = substitute(decl.substring(colon + 1), lookup, 0);
				if (value == null) {
					continue;
				}
				d = decl.substring(0, colon + 1) + value;
			}
			if (!d.isBlank()) {
				if (out.length() > 0) {
					out.append(';');
				}
				out.append(d);
			}
		}
		return out.toString();
	}

	/**
	 * {@code value} with each var() replaced, or null when one has no value and no fallback.
	 */
	static String substitute(final String value, final Function<String, String> lookup, final int depth) {
		int i = indexOfVar(value, 0);
		if (i < 0) {
			return value;
		}
		if (depth > MAX_DEPTH) {
			return null;
		}
		final StringBuilder out = new StringBuilder();
		int copied = 0;
		while (i >= 0) {
			final int open = i + 4;
			final int close = closingParen(value, open);
			if (close < 0) {
				return null;
			}
			final String args = value.substring(open, close);
			final int comma = args.indexOf(',');
			final String name = (comma < 0 ? args : args.substring(0, comma)).trim();
			String resolved = name.startsWith("--") ? lookup.apply(name) : null;
			if (resolved == null && comma >= 0) {
				resolved = args.substring(comma + 1);
			}
			if (resolved == null) {
				return null;
			}
			resolved = substitute(resolved.trim(), lookup, depth + 1);
			if (resolved == null) {
				return null;
			}
			out.append(value, copied, i).append(resolved);
			copied = close + 1;
			i = indexOfVar(value, copied);
		}
		return out.append(value, copied, value.length()).toString();
	}

	/** The custom properties the {@code :root} and {@code svg} rules of a style sheet declare, into {@code scope}. */
	static void rootRules(final String sheet, final Map<String, String> scope) {
		if (sheet == null || !sheet.contains("--")) {
			return;
		}
		int i = 0;
		while (i < sheet.length()) {
			final int open = sheet.indexOf('{', i);
			if (open < 0) {
				return;
			}
			final int close = sheet.indexOf('}', open);
			if (close < 0) {
				return;
			}
			// the text since the last block or statement: the selectors (an @media's prelude takes the next block)
			final int start = Math.max(Math.max(sheet.lastIndexOf('}', open), sheet.lastIndexOf(';', open)),
					sheet.lastIndexOf('{', open - 1)) + 1;
			for (final String selector : sheet.substring(start, open).split(",")) {
				final String s = selector.trim().toLowerCase(Locale.ROOT);
				if (s.equals(":root") || s.equals("svg") || s.equals("svg|svg")) {
					declare(sheet.substring(open + 1, close), scope);
					break;
				}
			}
			i = open + 1;
		}
	}

	/** The custom properties of declarations ({@code --a:b;c:d}), into {@code scope}. */
	private static void declare(final String text, final Map<String, String> scope) {
		for (final String decl : SvgCompat.split(text)) {
			final int colon = decl.indexOf(':');
			if (colon > 0) {
				final String name = decl.substring(0, colon).trim();
				if (name.startsWith("--")) {
					scope.put(name, decl.substring(colon + 1).trim());
				}
			}
		}
	}

	/** The index of the next {@code var(} from {@code from}, as a function name, or -1. */
	private static int indexOfVar(final String text, final int from) {
		for (int i = text.indexOf('(', from); i >= 0; i = text.indexOf('(', i + 1)) {
			if (i >= 3 && text.regionMatches(true, i - 3, "var", 0, 3)
					&& (i == 3 || !isNameChar(text.charAt(i - 4)))) {
				return i - 3;
			}
		}
		return -1;
	}

	private static boolean isNameChar(final char c) {
		return Character.isLetterOrDigit(c) || c == '-' || c == '_';
	}

	/** The index of the parenthesis closing the one before {@code from}, or -1. */
	private static int closingParen(final String text, final int from) {
		int depth = 1;
		for (int i = from; i < text.length(); ++i) {
			final char c = text.charAt(i);
			if (c == '(') {
				++depth;
			} else if (c == ')' && --depth == 0) {
				return i;
			}
		}
		return -1;
	}
}
