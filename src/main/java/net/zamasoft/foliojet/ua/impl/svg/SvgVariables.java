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
 * takes the rule's own custom properties, then those of the root (with those of the rules selecting the root by class
 * or id), whatever element the rule selects; the root's rules count in source order, not by specificity, and those
 * under an {@code @media} of a type other than print or all are left out.
 * </p>
 */
public final class SvgVariables {
	private static final String SVG_NS = "http://www.w3.org/2000/svg";

	/** The depth of var() within custom properties' values followed (a cycle ends here, as invalid). */
	private static final int MAX_DEPTH = 16;

	/**
	 * The longest value a var() substitution gives; a longer one is invalid, as a cycle (fourth codex review: custom
	 * properties of four var() each, ten deep, gave a million numbers).
	 */
	private static final int MAX_LENGTH = 65536;

	/** The most var() substituted for one value. */
	private static final int MAX_SUBSTITUTIONS = 10000;

	/**
	 * The most text the substitutions of one svg document give; the declarations and attributes after it go (seventh
	 * codex review: 32,768 declarations of 65,535 characters each passed every bound of one value).
	 */
	private static final long MAX_TOTAL = 1L << 23;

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
		final long[] left = { MAX_TOTAL };
		for (int i = 0; i < sheets.getLength(); ++i) {
			// a style element for another medium does not apply (third codex review: media="screen")
			final String media = ((Element) sheets.item(i)).getAttributeNS(null, "media");
			final Boolean holds = media.isBlank() ? Boolean.TRUE : media(media);
			if (holds != Boolean.FALSE) {
				rootRules(sheets.item(i).getTextContent(), rootScope, holds == null ? null : root);
			}
		}
		// the root's style attribute over its rules (third codex review)
		final Attr rootStyle = root.getAttributeNodeNS(null, "style");
		if (rootStyle != null && rootStyle.getValue().contains("--")) {
			declare(rootStyle.getValue(), rootScope);
		}
		// var() in the style sheets' rules, from the custom properties of the root (2026-12-22, measured round 115 of
		// COPPER 4, goguardian.com: the Hall Pass mockups declare their colours as custom properties of the svg's
		// class and fill with fill:var(--v-surface); Batik drew every panel black, and the text on it black)
		final Function<String, String> rootLookup = name -> {
			final String own = rootScope.get(name);
			return own != null || outer == null ? own : outer.apply(name);
		};
		for (int i = 0; i < sheets.getLength(); ++i) {
			final Node sheet = sheets.item(i);
			final String text = sheet.getTextContent();
			// a sheet for another medium is left alone, as Batik leaves it (eighth codex review: one for the screen used up
			// the document's budget)
			final String media = ((Element) sheet).getAttributeNS(null, "media");
			if (text != null && text.contains("--") && (media.isBlank() || printMedia("@media " + media))) {
				sheet.setTextContent(resolveSheet(text, rootLookup, root, left));
			}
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
			if (style != null && style.getValue().contains("--") && e != root) {
				scope = new HashMap<String, String>(scope);
				// an element's own declaration wins over an inherited !important one
				scope.keySet().removeIf(name -> name.startsWith("!"));
				declare(style.getValue(), scope);
			}
			resolveAttributes(e, scope, outer, left);
			for (Node child = e.getLastChild(); child != null; child = child.getPreviousSibling()) {
				if (child instanceof Element c) {
					elements.push(c);
					scopes.push(scope);
				}
			}
		}
	}

	private static void resolveAttributes(final Element e, final Map<String, String> scope,
			final Function<String, String> outer, final long[] left) {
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
				attr.setValue(resolveDeclarations(attr.getValue(), lookup, left));
				continue;
			}
			final String value = substitute(attr.getValue(), lookup, left);
			if (value == null) {
				e.removeAttributeNode(attr);
			} else {
				attr.setValue(value);
			}
		}
	}

	/** The declarations with their var() resolved; one that does not resolve goes. Custom properties stay. */
	private static String resolveDeclarations(final String text, final Function<String, String> lookup,
			final long[] left) {
		final StringBuilder out = new StringBuilder();
		for (final String decl : SvgCompat.split(text)) {
			final int colon = decl.indexOf(':');
			String d = decl;
			if (colon > 0 && !decl.substring(0, colon).trim().startsWith("--") && indexOfVar(decl, colon) >= 0) {
				final String value = substitute(decl.substring(colon + 1), lookup, left);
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
		return substitute(value, lookup, depth, new Run());
	}

	/** {@link #substitute(String, Function, int)} within what is {@code left} of the document's text. */
	private static String substitute(final String value, final Function<String, String> lookup, final long[] left) {
		if (left[0] <= 0) {
			return null;
		}
		final String out = substitute(value, lookup, 0);
		if (out != null) {
			left[0] -= out.length();
		}
		return out;
	}

	/**
	 * One value's substitution: the custom properties resolved so far, each resolved once (fifth and sixth codex reviews:
	 * empty values took 4 to the 15th var(), and a fallback of 4 KB was copied for each of 4,096), and the var() left.
	 */
	private static final class Run {
		final Map<String, String> resolved = new HashMap<String, String>();
		int budget = MAX_SUBSTITUTIONS;
	}

	private static String substitute(final String value, final Function<String, String> lookup, final int depth,
			final Run run) {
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
			if (--run.budget < 0) {
				return null;
			}
			// the arguments only (seventh codex review: indexOf to the end of the value for each var())
			int comma = open;
			while (comma < close && value.charAt(comma) != ',') {
				++comma;
			}
			if (comma == close) {
				comma = -1;
			}
			final String name = value.substring(open, comma < 0 ? close : comma).trim();
			String resolved = null;
			if (name.startsWith("--")) {
				resolved = run.resolved.get(name);
				if (resolved == null) {
					final String raw = lookup.apply(name);
					if (raw != null) {
						// a null ends the whole value, as before, so only what resolved is kept (the fallback of a
						// custom property whose own var() do not resolve was tried: it took the fallback inside a cycle
						// and the child's scope; eighth codex review)
						resolved = substitute(raw.trim(), lookup, depth + 1, run);
						if (resolved == null) {
							return null;
						}
						run.resolved.put(name, resolved);
					}
				}
			}
			if (resolved == null) {
				if (comma < 0) {
					return null;
				}
				resolved = substitute(value.substring(comma + 1, close).trim(), lookup, depth + 1, run);
				if (resolved == null) {
					return null;
				}
			}
			out.append(value, copied, i).append(resolved);
			if (out.length() > MAX_LENGTH) {
				return null;
			}
			copied = close + 1;
			i = indexOfVar(value, copied);
		}
		out.append(value, copied, value.length());
		return out.length() > MAX_LENGTH ? null : out.toString();
	}

	/**
	 * The style sheet with the var() of its declarations resolved; a declaration that does not resolve goes, and so do
	 * the custom properties. A rule's own custom properties come first (codex review 2026-12-22:
	 * {@code .price{--ink:black; fill:var(--ink)}} took the root's white), but not in a rule that selects the root,
	 * whose value {@code lookup} has from all its rules (a later {@code svg{--ink:black}} wins). Selectors and at-rule
	 * preludes stay as written; comments go (a var() in one dropped its declaration).
	 */
	static String resolveSheet(final String sheet0, final Function<String, String> lookup) {
		return resolveSheet(sheet0, lookup, null);
	}

	static String resolveSheet(final String sheet0, final Function<String, String> lookup, final Element root) {
		return resolveSheet(sheet0, lookup, root, new long[] { MAX_TOTAL });
	}

	private static String resolveSheet(final String sheet0, final Function<String, String> lookup, final Element root,
			final long[] left) {
		final String sheet = withoutComments(sheet0);
		final StringBuilder out = new StringBuilder();
		Function<String, String> blockLookup = lookup;
		int start = 0;
		for (int i = 0; i <= sheet.length(); ++i) {
			final char c = i < sheet.length() ? sheet.charAt(i) : '}';
			if (c == '(') {
				// a function's arguments may hold ';' (a data: URI): skip them whole
				final int close = closingParen(sheet, i + 1);
				if (close > 0) {
					i = close;
				}
				continue;
			}
			if (c != '{' && c != '}' && c != ';') {
				continue;
			}
			String segment = sheet.substring(start, Math.min(i, sheet.length()));
			final int colon = segment.indexOf(':');
			if (c != '{' && colon > 0) {
				if (segment.substring(0, colon).trim().startsWith("--")) {
					// read already, and Batik drops the whole sheet for one
					segment = "";
				} else if (indexOfVar(segment, colon) >= 0) {
					final String value = substitute(segment.substring(colon + 1), blockLookup, left);
					segment = value == null ? "" : segment.substring(0, colon + 1) + value;
				}
			}
			out.append(segment);
			if (i < sheet.length()) {
				out.append(c);
			}
			start = i + 1;
			if (c == '{') {
				// the custom properties of the block's own declarations (up to a nested block or its end)
				int end = start;
				while (end < sheet.length() && sheet.charAt(end) != '{' && sheet.charAt(end) != '}') {
					end = sheet.charAt(end) == '(' && closingParen(sheet, end + 1) > 0 ? closingParen(sheet, end + 1) + 1
							: end + 1;
				}
				final Map<String, String> own = new HashMap<String, String>();
				if (end < sheet.length() && sheet.charAt(end) == '}' && !selectsRootIn(segment, root)) {
					declare(sheet.substring(start, end), own);
				}
				blockLookup = own.isEmpty() ? lookup : name -> {
					final String value = own.get(name);
					return value != null ? value : lookup.apply(name);
				};
			} else if (c == '}') {
				blockLookup = lookup;
			}
		}
		return out.toString();
	}

	/** The text without its comments, strings and unquoted URLs kept as written. */
	private static String withoutComments(final String text) {
		if (!text.contains("/*")) {
			return text;
		}
		final StringBuilder out = new StringBuilder(text.length());
		int i = 0;
		while (i < text.length()) {
			final char c = text.charAt(i);
			if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '*') {
				final int end = text.indexOf("*/", i + 2);
				i = end < 0 ? text.length() : end + 2;
				// a comment is no space: rect/**/.a is rect.a (codex review); a space only where two names would join
				if (out.length() > 0 && i < text.length() && isNameChar(out.charAt(out.length() - 1))
						&& isNameChar(text.charAt(i))) {
					out.append(' ');
				}
				continue;
			}
			int next = i + 1;
			if (c == '"' || c == '\'') {
				while (next < text.length() && text.charAt(next) != c) {
					next += text.charAt(next) == '\\' ? 2 : 1;
				}
				next = Math.min(text.length(), next + 1);
			} else if (c == '(' && i >= 3 && text.regionMatches(true, i - 3, "url", 0, 3)
					&& (i == 3 || !isNameChar(text.charAt(i - 4))) && closingParen(text, i + 1) > 0) {
				// an unquoted URL may hold /* (other arguments lose their comments: var(--a/**/) is var(--a))
				next = closingParen(text, i + 1) + 1;
			}
			out.append(text, i, next);
			i = next;
		}
		return out.toString();
	}

	/**
	 * The custom properties the rules of a style sheet that select the root declare, into {@code scope}: {@code :root},
	 * {@code svg}, and a class or an id of the root, alone or after {@code svg}. Of a sheet with an {@code @media} of
	 * a feature not read ({@link #unreadMedia}), or with {@code root} null, only the first two, as before (twelfth to
	 * fourteenth codex reviews: .logo{--ink:none}, of a max-width or before one, hid a logo the deployed version drew).
	 * Known and left (fifteenth review, after reviews nine to fourteen had each found two or three such combinations):
	 * an !important custom property under an @media not read still wins over a later sheet's, and such a sheet reads
	 * a {@code svg} rule after a comment, which the deployed version missed.
	 */
	static void rootRules(final String sheet0, final Map<String, String> scope, final Element root) {
		if (sheet0 == null || !sheet0.contains("--")) {
			return;
		}
		final String sheet = withoutComments(sheet0);
		final Element of = root == null || unreadMedia(sheet) ? null : root;
		// whether the rules of each enclosing at-rule block apply in print, Batik's medium (MyUserAgent.getMedia; codex
		// review 2026-12-22: @media screen{.logo{--ink:white}} turned the print logo white)
		final ArrayDeque<Boolean> applies = new ArrayDeque<Boolean>();
		int start = 0;
		for (int i = 0; i < sheet.length(); ++i) {
			final char c = sheet.charAt(i);
			if (c == ';') {
				start = i + 1;
			} else if (c == '}') {
				applies.poll();
				start = i + 1;
			} else if (c == '{') {
				final String prelude = sheet.substring(start, i).trim();
				final boolean outer = applies.isEmpty() || applies.peek();
				if (prelude.startsWith("@")) {
					applies.push(outer && (!prelude.regionMatches(true, 0, "@media", 0, 6)
							|| media(prelude.substring(6)) != Boolean.FALSE));
					start = i + 1;
					continue;
				}
				final int close = sheet.indexOf('}', i);
				if (close < 0) {
					return;
				}
				if (outer && selectsRootIn(prelude, of)) {
					declare(sheet.substring(i + 1, close), scope);
				}
				i = close;
				start = close + 1;
			}
		}
	}

	private static final java.util.regex.Pattern MEDIA_PRELUDE = java.util.regex.Pattern.compile("@media([^{;}]*)\\{",
			java.util.regex.Pattern.CASE_INSENSITIVE);

	/**
	 * Whether a style sheet has an {@code @media}, at any depth (fourteenth codex review: nested in a rule), whose
	 * result depends on a feature not read ({@link #media}): such a sheet is given as before.
	 */
	static boolean unreadMedia(final String sheet) {
		final java.util.regex.Matcher m = MEDIA_PRELUDE.matcher(withoutComments(sheet));
		while (m.find()) {
			if (media(m.group(1)) == null) {
				return true;
			}
		}
		return false;
	}

	/** Whether a selector of a list selects the root: {@code :root}, {@code svg} or {@link #selectsRoot}. */
	private static boolean selectsRootIn(final String selectors, final Element root) {
		for (final String selector : selectors.split(",")) {
			final String s = selector.trim().toLowerCase(Locale.ROOT);
			if (s.equals(":root") || s.equals("svg") || s.equals("svg|svg") || selectsRoot(selector.trim(), root)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the rules of an at-rule block are taken in print: other than an @media whose queries do not hold
	 * ({@link #media}); one with a feature not read is taken, as every rule was before.
	 */
	static boolean printMedia(final String prelude) {
		final String p = prelude.toLowerCase(Locale.ROOT);
		return !p.startsWith("@media") || media(p.substring(6)) != Boolean.FALSE;
	}

	/**
	 * Whether a media query list holds in print, Batik's medium (MyUserAgent.getMedia): true, false, or null when it
	 * depends on a feature not read here. Of the features only prefers-color-scheme is read, light on paper (ninth codex
	 * review of round 115: a logo's white for dark mode was taken); the size of the viewport is not (tenth and eleventh:
	 * read as A4 it lost the rules of small svgs, and range syntax went unread).
	 */
	static Boolean media(final String list) {
		Boolean result = Boolean.FALSE;
		for (String query : list.toLowerCase(Locale.ROOT).split(",")) {
			// any white space between the words (fourth codex review: only<TAB>print)
			query = query.trim().replaceAll("\\s+", " ");
			if (query.startsWith("only ")) {
				query = query.substring(5).trim();
			}
			final boolean not = query.startsWith("not ");
			if (not) {
				query = query.substring(4).trim();
			}
			final String type = query.isEmpty() || query.startsWith("(") ? "all" : query.split("[\\s(]", 2)[0];
			final int paren = query.indexOf('(');
			Boolean holds = !type.equals("all") && !type.equals("print") ? Boolean.FALSE
					: paren < 0 ? Boolean.TRUE : features(query.substring(paren));
			if (not && holds != null) {
				holds = !holds;
			}
			if (holds == Boolean.TRUE) {
				return holds;
			}
			if (holds == null) {
				result = null;
			}
		}
		return result;
	}

	private static final java.util.regex.Pattern OR_NOT = java.util.regex.Pattern.compile("\\b(or|not)\\b");

	/** Whether the features of a media query ({@code (a: b) and (c: d)}) hold on paper, null if not read. */
	private static Boolean features(final String text) {
		if (OR_NOT.matcher(text).find()) {
			return null;
		}
		Boolean holds = Boolean.TRUE;
		for (final String part : text.split("\\band\\b")) {
			final String f = part.replace("(", "").replace(")", "").replace(" ", "");
			if (!f.startsWith("prefers-color-scheme:")) {
				holds = null;
			} else if (!f.substring(21).equals("light")) {
				return Boolean.FALSE;
			}
		}
		return holds;
	}

	private static final java.util.regex.Pattern IMPORTANT = java.util.regex.Pattern
			.compile("!\\s*important\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE);

	/**
	 * The custom properties of declarations ({@code --a:b;c:d}), into {@code scope}. An !important one is marked by a
	 * key of {@code !} and its name, and a later one that is not does not replace it.
	 */
	private static void declare(final String text, final Map<String, String> scope) {
		for (final String decl : SvgCompat.split(text)) {
			final int colon = decl.indexOf(':');
			if (colon > 0) {
				final String name = decl.substring(0, colon).trim();
				if (name.startsWith("--")) {
					// !important is the declaration's, not the value's (codex review: it went on to fill:var(--ink))
					final java.util.regex.Matcher important = IMPORTANT.matcher(decl.substring(colon + 1));
					if (important.find()) {
						scope.put("!" + name, "");
					} else if (scope.containsKey("!" + name)) {
						continue;
					}
					scope.put(name, important.replaceFirst("").trim());
				}
			}
		}
	}

	/** Whether a compound of classes and ids, alone or after {@code svg}, selects the root ({@code svg.a.b}, {@code #c}). */
	private static boolean selectsRoot(String selector, final Element root) {
		if (root == null) {
			return false;
		}
		if (selector.regionMatches(true, 0, "svg", 0, 3)) {
			selector = selector.substring(3);
		}
		if (selector.isEmpty()) {
			return false;
		}
		final String[] classes = root.getAttributeNS(null, "class").trim().split("\\s+");
		int i = 0;
		while (i < selector.length()) {
			final char kind = selector.charAt(i);
			if (kind != '.' && kind != '#') {
				return false;
			}
			int end = i + 1;
			while (end < selector.length() && isNameChar(selector.charAt(end))) {
				++end;
			}
			final String name = selector.substring(i + 1, end);
			if (name.isEmpty() || (kind == '#' ? !name.equals(root.getAttributeNS(null, "id"))
					: !java.util.Arrays.asList(classes).contains(name))) {
				return false;
			}
			i = end;
		}
		return true;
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
