package net.zamasoft.foliojet.css.parser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Rewrites the at-rule preludes that ph-css 8.2.1 cannot read into forms it can, before the stylesheet is parsed
 * (2026-10-09). ph-css's error recovery does not stop at the broken at-rule: inside an {@code @media} or
 * {@code @layer} block it drops every rule of that block, before and after, and after a broken statement it drops
 * the rule that follows.
 *
 * <ul>
 * <li>{@code @supports} conditions {@code selector()}, {@code font-tech()} and {@code font-format()} become
 * {@code (-foliojet-supports:1)} or {@code (-foliojet-supports:0)} ({@link #MARKER}), which
 * {@code CSSStyleSheetBuilder} evaluates to true or false. {@code selector(<complex-selector>)} is true when the
 * selector parses and every part of it is known (CSS Conditional 4: non-forgiving parsing, one complex selector);
 * {@code font-tech()} and {@code font-format()} are false (an unknown condition). ja.wikipedia's Vector skin starts an
 * {@code @media screen} block with {@code @supports not selector(:focus-visible)}, so the rule that hides the menus was
 * lost and every dropdown printed open.</li>
 * <li>{@code @supports} declaration conditions whose value is {@code true} or {@code false} (2026-12-14,
 * {@link #containsBoolean}): ph-css drops every rule after them to the end of the stylesheet. They become
 * {@code (-foliojet-supports:0)}, or {@code 1} for a custom property.</li>
 * <li>Other unreadable {@code @supports} declarations get the same markers (2026-12-20) so that Sass values such as
 * {@code $green} on unmc.edu no longer cause ph-css to drop the footer's flex rule and the rest of the sheet.</li>
 * <li>{@code @layer} names: ph-css has no grammar for the dotted names of nested layers ({@code @layer a.b {...}},
 * {@code @layer a.b, c.d;}). The dots become {@code \.}, which ph-css reads as part of one identifier;
 * {@link #layerNamePath} splits the name there again. daisyui's utilities ({@code @layer daisyui.l1.l2}) and
 * Docusaurus's theme ({@code @layer docusaurus.theme-classic}) were lost, with the outer layer around them. An escaped
 * dot written in the source ({@code a\.b}) is read as a separator too.</li>
 * <li>{@code @media} range features (Media Queries 4: {@code (width <= 996px)}, {@code (996px >= width)},
 * {@code (400px < width <= 700px)}): ph-css drops the whole {@code @media} block. Each becomes the Level 3 form joined
 * with {@code and}: {@code >=} {@code min-}, {@code <=} {@code max-}, {@code =} the plain feature, and the strict
 * {@code >} and {@code <} {@code -foliojet-gt-} and {@code -foliojet-lt-} ({@link #MEDIA_GT}, {@link #MEDIA_LT}), which
 * {@code CSSStyleSheetBuilder} evaluates. Docusaurus writes its breakpoints this way ({@code (width <= 996px)}).
 * Features other than width, height and aspect-ratio become {@code (-foliojet-unknown: 0)}, which does not match, as
 * before.</li>
 * <li>{@code @media} {@code not} before a condition with no media type (Media Queries 4,
 * {@code not (forced-colors: active)}, 2026-11-29): ph-css drops the rule, and inside a {@code @layer} block every rule
 * after it. It becomes {@code not all and (...)} ({@link #notWithoutType}).</li>
 * <li>{@code @media} conditions in parentheses, with {@code or}, or with {@code not} before a group (Media Queries 4:
 * {@code ((min-width: 768px))}, {@code ((a) and (b))}, {@code (a) or (b)}, {@code not ((a))}, 2026-12-14): ph-css drops
 * the rule, and inside a {@code @layer} or {@code @media} block every rule after it. They become the Level 3 list of
 * the same meaning ({@link #booleanMedia}).</li>
 * <li>{@code @media} without a query, which holds for all media (CSS Conditional 3, 2026-12-25, tabiiro.jp: its style
 * sheet is mostly {@code @media{...}} blocks): ph-css drops the block, and the block after it. It becomes
 * {@code @media all}.</li>
 * <li>{@code @page} selectors' {@code :nth(An+B [of name])} (CSS GCPM 3, 2026-10-28): ph-css drops the whole
 * stylesheet. Each becomes the pseudo-class {@code :-foliojet-nth-...} ({@link #rewritePage}), which
 * {@code CSSStyleSheetBuilder} reads back ({@link #decodePageNth}).</li>
 * <li>{@code @import}'s {@code layer}, {@code layer(<name>)} and {@code supports(<condition>)} (CSS Cascade 5,
 * 2026-11-25): ph-css drops the whole stylesheet for the last two, and the import for the first. They become one more
 * media query, {@code (-foliojet-import-layer: x...)} and {@code (-foliojet-import-supports: x...)}
 * ({@link #IMPORT_LAYER}, {@link #IMPORT_SUPPORTS}, {@link #rewriteImport}), which {@code CSSStyleSheetBuilder} reads
 * back ({@link #decodeImportValue}). The HTML papers of arXiv import their whole stylesheet with
 * {@code @import "ar5iv.css" layer(ar5iv)}: none of it applied.</li>
 * </ul>
 *
 * <p>
 * Strings, comments, escapes and everything outside these preludes are copied unchanged.
 * </p>
 */
public final class AtRulePreludeRewriter {
	/** The property name of the replacement condition for {@code @supports} functions and declarations. */
	public static final String MARKER = "-foliojet-supports";

	/** The prefix of a strict "greater than" media feature written as a range ({@code width > 400px}). */
	public static final String MEDIA_GT = "-foliojet-gt-";

	/** The prefix of a strict "less than" media feature written as a range ({@code width < 400px}). */
	public static final String MEDIA_LT = "-foliojet-lt-";

	/** The media feature an {@code @import}'s layer becomes; its value is {@link #decodeImportValue encoded}. */
	public static final String IMPORT_LAYER = "-foliojet-import-layer";

	/** The media feature an {@code @import}'s {@code supports()} condition becomes. */
	public static final String IMPORT_SUPPORTS = "-foliojet-import-supports";

	private AtRulePreludeRewriter() {
		// utility
	}

	/** Rewrites preludes without probing ph-css for unreadable declarations. */
	public static String rewrite(final String css, final Predicate<String> selectorSupported) {
		return rewrite(css, selectorSupported, condition -> true);
	}

	/**
	 * Rewrites every {@code @supports}, {@code @layer} and {@code @media} prelude.
	 *
	 * @param css                 a stylesheet
	 * @param selectorSupported   tells whether one complex selector (the argument of {@code selector()}, trimmed) is
	 *                            supported
	 * @param declarationReadable tells whether ph-css can read a declaration condition (without its parentheses)
	 * @return the stylesheet, the same instance when nothing changes
	 */
	public static String rewrite(final String css, final Predicate<String> selectorSupported,
			final Predicate<String> declarationReadable) {
		if (css.indexOf('@') == -1) {
			return css;
		}
		final String lower = css.toLowerCase(Locale.ROOT);
		if (!lower.contains("@supports") && !lower.contains("@layer") && !lower.contains("@media")
				&& !lower.contains("@page") && !lower.contains("@import")) {
			return css;
		}
		final StringBuilder out = new StringBuilder(css.length());
		final int n = css.length();
		int i = 0;
		boolean changed = false;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				final int end = commentEnd(css, i);
				out.append(css, i, end);
				i = end;
			} else if (c == '"' || c == '\'') {
				final int end = stringEnd(css, i);
				out.append(css, i, end);
				i = end;
			} else if (c == '\\') {
				final int end = Math.min(n, i + 2);
				out.append(css, i, end);
				i = end;
			} else if (c == '@' && atKeyword(css, i, "supports")) {
				out.append(css, i, i + 9);
				i += 9;
				final int end = preludeEnd(css, i);
				final String prelude = css.substring(i, end);
				final String rewritten = rewriteSupports(prelude, selectorSupported, declarationReadable);
				changed |= !rewritten.equals(prelude);
				out.append(rewritten);
				i = end;
			} else if (c == '@' && atKeyword(css, i, "media")) {
				out.append(css, i, i + 6);
				i += 6;
				final int end = preludeEnd(css, i);
				final String prelude = css.substring(i, end);
				final String rewritten = end < n && css.charAt(end) == '{' && withoutComments(prelude).isBlank() ? " all"
						: mediaQueryList(prelude);
				changed |= !rewritten.equals(prelude);
				out.append(rewritten);
				i = end;
			} else if (c == '@' && atKeyword(css, i, "page")) {
				out.append(css, i, i + 5);
				i += 5;
				// Up to the block, past comments and strings: an unclosed :nth( must not carry the scan past it
				int end = i;
				while (end < n && css.charAt(end) != '{' && css.charAt(end) != ';' && css.charAt(end) != '}') {
					if (css.charAt(end) == '/' && end + 1 < n && css.charAt(end + 1) == '*') {
						end = commentEnd(css, end);
					} else if (css.charAt(end) == '"' || css.charAt(end) == '\'') {
						end = stringEnd(css, end);
					} else {
						end += css.charAt(end) == '\\' ? 2 : 1;
					}
				}
				end = Math.min(end, n);
				final String prelude = css.substring(i, end);
				final String rewritten = rewritePage(prelude);
				changed |= !rewritten.equals(prelude);
				out.append(rewritten);
				i = end;
			} else if (c == '@' && atKeyword(css, i, "import")) {
				out.append(css, i, i + 7);
				i += 7;
				final int end = preludeEnd(css, i);
				final String prelude = css.substring(i, end);
				final String rewritten = rewriteImport(prelude);
				changed |= !rewritten.equals(prelude);
				out.append(rewritten);
				i = end;
			} else if (c == '@' && atKeyword(css, i, "layer")) {
				out.append(css, i, i + 6);
				i += 6;
				final int end = preludeEnd(css, i);
				final String prelude = css.substring(i, end);
				final String rewritten = rewriteLayer(prelude);
				changed |= !rewritten.equals(prelude);
				out.append(rewritten);
				i = end;
			} else {
				out.append(c);
				++i;
			}
		}
		return changed ? out.toString() : css;
	}

	/**
	 * Splits a layer name as ph-css returns it (raw, after {@link #rewrite}) into the names of the layer and its
	 * ancestors, outermost first, with CSS escapes resolved: {@code "a\.b\.c"} gives {@code [a, b, c]}.
	 */
	public static List<String> layerNamePath(final String raw) {
		final List<String> path = new ArrayList<>();
		int start = 0;
		for (int i = 0; i < raw.length(); ++i) {
			if (raw.charAt(i) == '\\' && i + 1 < raw.length()) {
				if (raw.charAt(i + 1) == '.') {
					path.add(unescape(raw.substring(start, i).trim()));
					start = i + 2;
				}
				++i;
			}
		}
		path.add(unescape(raw.substring(start).trim()));
		return path;
	}

	/** Resolves CSS escapes ({@code \41 }, {@code \.}) in an identifier. */
	static String unescape(final String s) {
		if (s.indexOf('\\') == -1) {
			return s;
		}
		final StringBuilder out = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); ++i) {
			final char c = s.charAt(i);
			if (c != '\\' || i + 1 >= s.length()) {
				out.append(c);
				continue;
			}
			int j = i + 1;
			while (j < s.length() && j < i + 7 && Character.digit(s.charAt(j), 16) != -1) {
				++j;
			}
			if (j > i + 1) {
				final int cp = Integer.parseInt(s.substring(i + 1, j), 16);
				out.appendCodePoint(cp == 0 || cp > Character.MAX_CODE_POINT || (cp >= 0xD800 && cp <= 0xDFFF)
						? 0xFFFD : cp);
				if (j < s.length() && Character.isWhitespace(s.charAt(j))) {
					++j;
				}
				i = j - 1;
			} else {
				out.append(s.charAt(i + 1));
				++i;
			}
		}
		return out.toString();
	}

	private static boolean atKeyword(final String css, final int at, final String name) {
		final int end = at + 1 + name.length();
		return css.regionMatches(true, at + 1, name, 0, name.length())
				&& (end >= css.length() || !isNameChar(css.charAt(end)));
	}

	/** Rewrites the function and declaration conditions of one {@code @supports} prelude. */
	private static String rewriteSupports(final String prelude, final Predicate<String> selectorSupported,
			final Predicate<String> declarationReadable) {
		final StringBuilder out = new StringBuilder(prelude.length());
		final int n = prelude.length();
		int i = 0;
		while (i < n) {
			final char c = prelude.charAt(i);
			if (c == '/' && i + 1 < n && prelude.charAt(i + 1) == '*') {
				final int end = commentEnd(prelude, i);
				out.append(prelude, i, end);
				i = end;
				continue;
			}
			if (c == '"' || c == '\'') {
				final int end = stringEnd(prelude, i);
				out.append(prelude, i, end);
				i = end;
				continue;
			}
			if (c == '(') {
				final int nameStart = skipSpaces(prelude, i + 1);
				final int colon = declarationColon(prelude, nameStart);
				if (colon != -1) {
					final int close = groupEnd(prelude, i);
					if (close == -1) {
						out.append(prelude, i, n);
						break;
					}
					if (containsBoolean(prelude, colon + 1, close - 1)
							|| !declarationReadable.test(prelude.substring(i + 1, close - 1))) {
						final boolean custom = prelude.startsWith("--", nameStart);
						out.append('(').append(MARKER).append(':').append(custom ? '1' : '0').append(')');
					} else {
						// Parentheses inside the value are not further conditions.
						out.append(prelude, i, close);
					}
					i = close;
					continue;
				}
			}
			if (isNameStart(c) && (i == 0 || !isNameChar(prelude.charAt(i - 1)))) {
				int j = i;
				while (j < n && isNameChar(prelude.charAt(j))) {
					++j;
				}
				final String name = prelude.substring(i, j).toLowerCase(Locale.ROOT);
				if (j < n && prelude.charAt(j) == '('
						&& (name.equals("selector") || name.equals("font-tech") || name.equals("font-format"))) {
					final int close = closingParen(prelude, j);
					final String argument = prelude.substring(j + 1, Math.max(j + 1, close - 1)).trim();
					final boolean value = name.equals("selector") && !argument.isEmpty()
							&& !hasTopLevelComma(argument) && selectorSupported.test(argument);
					out.append('(').append(MARKER).append(':').append(value ? '1' : '0').append(')');
					i = close;
					continue;
				}
				out.append(prelude, i, j);
				i = j;
				continue;
			}
			out.append(c);
			++i;
		}
		return out.toString();
	}

	/** The colon after a property name, or -1 for a group of conditions. */
	private static int declarationColon(final String s, final int nameStart) {
		if (nameStart >= s.length() || !isNameStart(s.charAt(nameStart))) {
			return -1;
		}
		int i = nameStart + 1;
		while (i < s.length() && isNameChar(s.charAt(i))) {
			++i;
		}
		i = skipSpaces(s, i);
		return i < s.length() && s.charAt(i) == ':' ? i : -1;
	}

	/**
	 * Whether the value holds the identifier {@code true} or {@code false}. ph-css lexes those words as keywords and
	 * cannot read the condition, and its error recovery dropped every rule after it to the end of the stylesheet
	 * (2026-12-14, taylorswift.com: SweetAlert2's Edge test {@code @supports (-ms-accelerator:true)} came before the
	 * {@code .sr-only} rules, so the text for screen readers printed over the page). No property takes these values, so
	 * the condition is false; a custom property takes any value, so it is true.
	 */
	private static boolean containsBoolean(final String condition, int i, final int n) {
		while (i < n) {
			final char c = condition.charAt(i);
			if (c == '/' && i + 1 < n && condition.charAt(i + 1) == '*') {
				i = commentEnd(condition, i);
			} else if (c == '"' || c == '\'') {
				i = stringEnd(condition, i);
			} else if (c == '\\') {
				i += 2;
			} else if (isNameStart(c)) {
				final int start = i;
				while (i < n && isNameChar(condition.charAt(i))) {
					++i;
				}
				final String word = condition.substring(start, i);
				if (word.equalsIgnoreCase("true") || word.equalsIgnoreCase("false")) {
					return true;
				}
			} else {
				++i;
			}
		}
		return false;
	}

	/**
	 * Moves the {@code layer}, {@code layer(<name>)} and {@code supports(<condition>)} of one {@code @import} prelude
	 * (in this order, after the URL) into one more media query at the end: {@code @import "a.css" layer(x) screen}
	 * becomes {@code @import "a.css" screen, (-foliojet-import-layer: x78)}. The query has no media type, so it does not
	 * change which media the import is for. A prelude without them is returned unchanged.
	 */
	static String rewriteImport(final String prelude) {
		final int n = prelude.length();
		int i = skipSpaces(prelude, 0);
		if (i < n && (prelude.charAt(i) == '"' || prelude.charAt(i) == '\'')) {
			i = stringEnd(prelude, i);
		} else if (prelude.regionMatches(true, i, "url(", 0, 4)) {
			i = closingParen(prelude, i + 3);
		} else {
			return prelude;
		}
		final int urlEnd = i;
		i = skipSpaces(prelude, i);
		String layer = null;
		if (prelude.regionMatches(true, i, "layer", 0, 5)) {
			final int after = i + 5;
			if (after < n && prelude.charAt(after) == '(') {
				final int close = closingParen(prelude, after);
				if (prelude.charAt(close - 1) != ')'
						|| withoutComments(prelude.substring(after + 1, close - 1)).isEmpty()) {
					return prelude;
				}
				layer = withoutComments(prelude.substring(after + 1, close - 1));
				i = skipSpaces(prelude, close);
			} else if (after >= n || !isNameChar(prelude.charAt(after))) {
				layer = "";
				i = skipSpaces(prelude, after);
			}
		}
		String supports = null;
		if (prelude.regionMatches(true, i, "supports(", 0, 9)) {
			final int close = closingParen(prelude, i + 8);
			if (prelude.charAt(close - 1) != ')') {
				return prelude;
			}
			supports = withoutComments(prelude.substring(i + 9, close - 1));
			i = skipSpaces(prelude, close);
		}
		// The media query list in the forms @media takes (2026-12-14): ph-css reads only Level 3 here too, so with
		// @import url(a.css) ((min-width: 2px)) or (a) or (b) the stylesheet never applied
		final String media = mediaQueryList(prelude.substring(i)).trim();
		if (layer == null && supports == null) {
			return media.equals(prelude.substring(i).trim()) ? prelude
					: prelude.substring(0, urlEnd) + (media.isEmpty() ? "" : " " + media);
		}
		final StringBuilder out = new StringBuilder(prelude.length() + 64).append(prelude, 0, urlEnd).append(' ');
		if (!media.isEmpty()) {
			out.append(media).append(", ");
		}
		if (layer != null) {
			out.append('(').append(IMPORT_LAYER).append(": ").append(encodeImportValue(layer)).append(')');
		}
		if (supports != null) {
			out.append(layer != null ? " and (" : "(").append(IMPORT_SUPPORTS).append(": ")
					.append(encodeImportValue(supports)).append(')');
		}
		return out.toString();
	}

	/**
	 * A media query list ({@code @media}'s prelude, or what follows an {@code @import}'s URL) in the forms ph-css reads:
	 * range features ({@link #rewriteMedia}), the Media Queries 4 boolean conditions ({@link #booleanMedia}) and
	 * {@code not} without a media type ({@link #notWithoutType}).
	 */
	static String mediaQueryList(final String prelude) {
		return notWithoutType(booleanMedia(rewriteMedia(prelude)));
	}

	/** {@code x} and the hex of the text's UTF-8: an identifier, whatever the text. */
	private static String encodeImportValue(final String text) {
		final StringBuilder out = new StringBuilder("x");
		for (final byte b : text.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
			out.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
		}
		return out.toString();
	}

	/**
	 * The text of a value of {@link #IMPORT_LAYER} or {@link #IMPORT_SUPPORTS}: the layer's name (empty for an
	 * anonymous layer) or the condition; null when the value was not written by {@link #rewriteImport}.
	 */
	public static String decodeImportValue(final String value) {
		final String v = value == null ? "" : value.trim();
		if (!v.startsWith("x") || v.length() % 2 == 0) {
			return null;
		}
		final byte[] bytes = new byte[(v.length() - 1) / 2];
		for (int k = 0; k < bytes.length; ++k) {
			final int hi = Character.digit(v.charAt(1 + 2 * k), 16), lo = Character.digit(v.charAt(2 + 2 * k), 16);
			if (hi == -1 || lo == -1) {
				return null;
			}
			bytes[k] = (byte) (hi << 4 | lo);
		}
		return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
	}

	/** The index of the first character from {@code i} that is neither whitespace nor in a comment. */
	private static int skipSpaces(final String s, int i) {
		while (i < s.length()) {
			if (Character.isWhitespace(s.charAt(i))) {
				++i;
			} else if (s.startsWith("/*", i)) {
				i = commentEnd(s, i);
			} else {
				break;
			}
		}
		return i;
	}

	/** The text without its comments (outside strings), trimmed. */
	static String withoutComments(final String s) {
		if (!s.contains("/*")) {
			return s.trim();
		}
		final StringBuilder out = new StringBuilder(s.length());
		for (int i = 0; i < s.length();) {
			final char c = s.charAt(i);
			if (c == '/' && s.startsWith("/*", i)) {
				i = commentEnd(s, i);
				out.append(' ');
			} else if (c == '"' || c == '\'') {
				final int end = stringEnd(s, i);
				out.append(s, i, end);
				i = end;
			} else {
				out.append(c);
				++i;
			}
		}
		return out.toString().trim();
	}

	/** {@code not}, spaces and an opening parenthesis at the start of one media query. */
	private static final java.util.regex.Pattern NOT_WITHOUT_TYPE = java.util.regex.Pattern
			.compile("^(\\s*not)(\\s+)(?=\\()", java.util.regex.Pattern.CASE_INSENSITIVE);

	/**
	 * A media query that negates a condition with no media type (Media Queries 4: {@code not (forced-colors: active)})
	 * becomes {@code not all and (...)}, the Level 3 form with the same meaning (2026-11-29). ph-css reads {@code not}
	 * only before a media type: it dropped the rule, and inside a {@code @layer} block every rule after it. arXiv's
	 * stylesheet has {@code @media not (forced-colors: active)} early in its {@code @layer components}, and the list
	 * bullets took a line of their own. Each query of a comma-separated list is rewritten by itself.
	 */
	static String notWithoutType(final String prelude) {
		final int not = prelude.toLowerCase(Locale.ROOT).indexOf("not");
		if (not == -1) {
			return prelude;
		}
		final StringBuilder out = new StringBuilder(prelude.length() + 16);
		int depth = 0;
		int start = 0;
		for (int i = 0; i <= prelude.length(); ++i) {
			final char c = i < prelude.length() ? prelude.charAt(i) : ',';
			if (c == '(') {
				++depth;
			} else if (c == ')') {
				depth = Math.max(0, depth - 1);
			} else if (c == ',' && (depth == 0 || i == prelude.length())) {
				final String query = prelude.substring(start, i);
				out.append(NOT_WITHOUT_TYPE.matcher(query).replaceFirst("$1 all and$2"));
				if (i < prelude.length()) {
					out.append(',');
				}
				start = i + 1;
			}
		}
		return out.toString();
	}

	/** The most queries one condition becomes ({@link #booleanMedia}); a longer one does not match. */
	private static final int MAX_MEDIA_TERMS = 32;

	/** What a media condition Level 3 cannot write becomes: a feature that does not match. */
	private static final String MEDIA_UNKNOWN = "(-foliojet-unknown: 0)";

	/** A parenthesized group of a media query, without its parentheses. */
	private record MediaGroup(String inner) {
	}

	/** A media condition: a feature, its negation, or features joined with and or with or. */
	private sealed interface MediaCondition permits MediaFeature, MediaNot, MediaJunction {
	}

	private record MediaFeature(String text) implements MediaCondition {
	}

	private record MediaNot(MediaCondition condition) implements MediaCondition {
	}

	private record MediaJunction(boolean and, List<MediaCondition> parts) implements MediaCondition {
	}

	/**
	 * The Media Queries 4 conditions ph-css cannot read, written in the Level 3 form with the same meaning (2026-12-14):
	 * groups in parentheses ({@code ((min-width: 768px))}, as PostCSS writes custom media, {@code ((a) and (b))},
	 * {@code screen and ((a))}), {@code or}, and {@code not} before a group or inside one. ph-css dropped the rule, and
	 * inside an {@code @layer} or {@code @media} block every rule after it: freundin.de's stylesheet has 256 of
	 * {@code @media ((min-width: ...))} in its {@code @layer base} blocks, the teasers lost their
	 * {@code display: grid}, and each thumbnail, a square of {@code padding-top: 100%}, took the width of the page
	 * (12 pages for Chrome's 3, real-site round 60).
	 *
	 * <p>
	 * The condition becomes a list of queries, one per term of its disjunctive normal form: features joined with
	 * {@code and} (after the media type, if any), or a single negated feature as {@code not all and (f)}. A term that
	 * mixes negated features with others, which Level 3 cannot write, becomes {@link #MEDIA_UNKNOWN}, which does not
	 * match, and so does a query with these forms that does not parse ({@code screen and (a) or (b)}; Media Queries 4
	 * makes it {@code not all}), and {@code not <type> and ...} with more than one term. Each query of a comma-separated
	 * list is rewritten by itself; a query without these forms and a prelude with comments are kept as they are.
	 * </p>
	 */
	static String booleanMedia(final String prelude) {
		if (prelude.indexOf('(') == -1 || prelude.contains("/*")) {
			return prelude;
		}
		final StringBuilder out = new StringBuilder(prelude.length() + 16);
		boolean changed = false;
		int depth = 0;
		int start = 0;
		for (int i = 0; i <= prelude.length(); ++i) {
			final char c = i < prelude.length() ? prelude.charAt(i) : ',';
			if (i < prelude.length() && (c == '"' || c == '\'')) {
				i = stringEnd(prelude, i) - 1;
			} else if (i < prelude.length() && c == '\\') {
				++i;
			} else if (c == '(') {
				++depth;
			} else if (c == ')') {
				depth = Math.max(0, depth - 1);
			} else if (c == ',' && (depth == 0 || i == prelude.length())) {
				final String query = prelude.substring(start, Math.min(i, prelude.length()));
				final String rewritten = booleanQuery(query.strip());
				if (rewritten == null) {
					out.append(query);
				} else {
					final String lead = query.substring(0, query.length() - query.stripLeading().length());
					final String trail = query.substring(query.stripTrailing().length());
					out.append(lead).append(rewritten).append(trail);
					changed = true;
				}
				if (i < prelude.length()) {
					out.append(',');
				}
				start = i + 1;
			}
		}
		return changed ? out.toString() : prelude;
	}

	/** One media query in the Level 3 form ({@link #booleanMedia}), or null to keep it as it is. */
	private static String booleanQuery(final String query) {
		final List<Object> tokens = mediaTokens(query);
		if (tokens == null || tokens.isEmpty() || !hasBooleanMedia(tokens)) {
			return null;
		}
		String prefix = "";
		String type = null;
		int i = 0;
		if (tokens.size() > 1 && (isWord(tokens.get(0), "not") || isWord(tokens.get(0), "only"))
				&& tokens.get(1) instanceof String second && !isMediaKeyword(second)) {
			prefix = ((String) tokens.get(0)).toLowerCase(Locale.ROOT) + " ";
			type = second;
			i = 2;
		} else if (tokens.get(0) instanceof String first && !isMediaKeyword(first)) {
			type = first;
			i = 1;
		}
		final MediaCondition condition;
		if (type != null) {
			condition = i + 1 < tokens.size() && isWord(tokens.get(i), "and")
					? mediaCondition(tokens, i + 1, tokens.size())
					: null;
		} else {
			condition = mediaCondition(tokens, 0, tokens.size());
		}
		// A query that does not parse is not all (Media Queries 4: screen and (a) or (b), not (a) or (b))
		if (condition == null || condition instanceof MediaJunction junction && !junction.and() && type != null) {
			return MEDIA_UNKNOWN;
		}
		final List<List<String>> terms = disjunctiveTerms(condition, false);
		final String typed = type == null ? "" : prefix + type + " and ";
		if (terms == null || prefix.startsWith("not")
				&& (terms.size() != 1 || terms.get(0).stream().anyMatch(f -> f.startsWith("!")))) {
			// not screen and ((a) or (b)): Level 3 cannot write it either
			return MEDIA_UNKNOWN;
		}
		final List<String> queries = new ArrayList<>(terms.size());
		for (final List<String> term : terms) {
			final boolean negated = term.stream().anyMatch(f -> f.startsWith("!"));
			if (!negated) {
				queries.add(typed + String.join(" and ", term));
			} else if (term.size() == 1 && type == null) {
				queries.add("not all and " + term.get(0).substring(1));
			} else {
				queries.add(typed + MEDIA_UNKNOWN);
			}
		}
		return String.join(", ", queries);
	}

	/** Whether the tokens of a query hold a nested group, {@code or}, or {@code not} after its start. */
	private static boolean hasBooleanMedia(final List<Object> tokens) {
		for (int i = 0; i < tokens.size(); ++i) {
			final Object token = tokens.get(i);
			if (token instanceof MediaGroup group) {
				final List<Object> inner = mediaTokens(group.inner());
				if (inner != null && !inner.isEmpty()
						&& (inner.get(0) instanceof MediaGroup || isWord(inner.get(0), "not"))) {
					return true;
				}
			} else if (isWord(token, "or") || i > 0 && isWord(token, "not")) {
				return true;
			}
		}
		return false;
	}

	/** The condition of the tokens [from, to), or null when they are not one. */
	private static MediaCondition mediaCondition(final List<Object> tokens, final int from, final int to) {
		if (from >= to) {
			return null;
		}
		if (isWord(tokens.get(from), "not")) {
			final MediaCondition negated = to - from == 2 ? mediaInParens(tokens.get(from + 1)) : null;
			return negated == null ? null : new MediaNot(negated);
		}
		final List<MediaCondition> parts = new ArrayList<>();
		String op = null;
		for (int i = from; i < to; i += 2) {
			final MediaCondition part = mediaInParens(tokens.get(i));
			if (part == null) {
				return null;
			}
			parts.add(part);
			if (i + 1 < to) {
				if (!(tokens.get(i + 1) instanceof String word) || i + 2 >= to) {
					return null;
				}
				final String lower = word.toLowerCase(Locale.ROOT);
				if (!lower.equals("and") && !lower.equals("or") || op != null && !op.equals(lower)) {
					// and and or mixed without parentheses is not a condition
					return null;
				}
				op = lower;
			}
		}
		return parts.size() == 1 ? parts.get(0) : new MediaJunction("and".equals(op), parts);
	}

	/** A group as a condition: a nested condition, or a feature (anything else in parentheses, kept as written). */
	private static MediaCondition mediaInParens(final Object token) {
		if (!(token instanceof MediaGroup group)) {
			return null;
		}
		final List<Object> inner = mediaTokens(group.inner());
		if (inner != null && !inner.isEmpty() && (inner.get(0) instanceof MediaGroup || isWord(inner.get(0), "not"))) {
			return mediaCondition(inner, 0, inner.size());
		}
		return new MediaFeature("(" + group.inner().strip() + ")");
	}

	/**
	 * The terms of the condition's disjunctive normal form, each a list of features ({@code !} before a negated one),
	 * or null past {@link #MAX_MEDIA_TERMS}.
	 */
	private static List<List<String>> disjunctiveTerms(final MediaCondition condition, final boolean negated) {
		if (condition instanceof MediaFeature feature) {
			return List.of(List.of((negated ? "!" : "") + feature.text()));
		}
		if (condition instanceof MediaNot not) {
			return disjunctiveTerms(not.condition(), !negated);
		}
		final MediaJunction junction = (MediaJunction) condition;
		// De Morgan: a negated and is an or of the negations, a negated or an and
		final boolean conjunction = junction.and() != negated;
		List<List<String>> terms = conjunction ? List.of(List.of()) : List.of();
		for (final MediaCondition part : junction.parts()) {
			final List<List<String>> partTerms = disjunctiveTerms(part, negated);
			if (partTerms == null) {
				return null;
			}
			final List<List<String>> next = new ArrayList<>();
			if (conjunction) {
				for (final List<String> a : terms) {
					for (final List<String> b : partTerms) {
						final List<String> ab = new ArrayList<>(a);
						ab.addAll(b);
						next.add(ab);
					}
				}
			} else {
				next.addAll(terms);
				next.addAll(partTerms);
			}
			if (next.size() > MAX_MEDIA_TERMS) {
				return null;
			}
			terms = next;
		}
		return terms;
	}

	/**
	 * The words and parenthesized groups of one media query, or null when it holds anything else (a colon, a string
	 * outside parentheses, an unclosed group).
	 */
	private static List<Object> mediaTokens(final String query) {
		final List<Object> tokens = new ArrayList<>();
		final int n = query.length();
		int i = 0;
		while (i < n) {
			final char c = query.charAt(i);
			if (Character.isWhitespace(c)) {
				++i;
			} else if (c == '(') {
				final int close = groupEnd(query, i);
				if (close == -1) {
					return null;
				}
				tokens.add(new MediaGroup(query.substring(i + 1, close - 1)));
				i = close;
			} else if (isNameStart(c)) {
				int j = i + 1;
				while (j < n && isNameChar(query.charAt(j))) {
					++j;
				}
				tokens.add(query.substring(i, j));
				i = j;
			} else {
				return null;
			}
		}
		return tokens;
	}

	/** The index after the parenthesis that closes the one at open, or -1 when it is not closed. */
	private static int groupEnd(final String s, final int open) {
		int depth = 0;
		int i = open;
		while (i < s.length()) {
			final char c = s.charAt(i);
			if (s.startsWith("/*", i)) {
				i = commentEnd(s, i);
				continue;
			}
			if (c == '"' || c == '\'') {
				i = stringEnd(s, i);
				continue;
			}
			if (c == '\\') {
				i += 2;
				continue;
			}
			if (c == '(') {
				++depth;
			} else if (c == ')' && --depth == 0) {
				return i + 1;
			}
			++i;
		}
		return -1;
	}

	private static boolean isWord(final Object token, final String word) {
		return token instanceof String s && s.equalsIgnoreCase(word);
	}

	/** The words of a media query that are not a media type. */
	private static boolean isMediaKeyword(final String word) {
		return word.equalsIgnoreCase("not") || word.equalsIgnoreCase("only") || word.equalsIgnoreCase("and")
				|| word.equalsIgnoreCase("or");
	}

	/** Rewrites the range features of one {@code @media} prelude (every parenthesized group, nested ones too). */
	static String rewriteMedia(final String prelude) {
		if (prelude.indexOf('<') == -1 && prelude.indexOf('>') == -1 && prelude.indexOf('=') == -1) {
			return prelude;
		}
		final StringBuilder out = new StringBuilder(prelude.length() + 16);
		final int n = prelude.length();
		int i = 0;
		while (i < n) {
			final char c = prelude.charAt(i);
			if (c == '/' && i + 1 < n && prelude.charAt(i + 1) == '*') {
				final int end = commentEnd(prelude, i);
				out.append(prelude, i, end);
				i = end;
			} else if (c == '"' || c == '\'') {
				final int end = stringEnd(prelude, i);
				out.append(prelude, i, end);
				i = end;
			} else if (c == '(') {
				final int close = closingParen(prelude, i);
				final boolean closed = close - 1 > i && prelude.charAt(close - 1) == ')';
				final String inner = prelude.substring(i + 1, closed ? close - 1 : close);
				final String range = closed ? rangeFeature(inner) : null;
				if (range != null) {
					out.append(range);
				} else {
					out.append('(').append(rewriteMedia(inner)).append(closed ? ")" : "");
				}
				i = close;
			} else {
				out.append(c);
				++i;
			}
		}
		return out.toString();
	}

	/**
	 * The Level 3 form of one parenthesized range feature ({@code width <= 996px} without the parentheses), or null
	 * when the group is not a range (a plain {@code (min-width: 400px)}, a nested condition).
	 */
	private static String rangeFeature(final String inner) {
		final List<String> parts = new ArrayList<>();
		final List<String> ops = new ArrayList<>();
		int depth = 0;
		int start = 0;
		for (int i = 0; i < inner.length(); ++i) {
			final char c = inner.charAt(i);
			if (c == '"' || c == '\'') {
				i = stringEnd(inner, i) - 1;
			} else if (c == '(') {
				++depth;
			} else if (c == ')') {
				--depth;
			} else if (depth == 0 && c == ':') {
				return null;
			} else if (depth == 0 && (c == '<' || c == '>' || c == '=')) {
				final boolean eq = c != '=' && i + 1 < inner.length() && inner.charAt(i + 1) == '=';
				parts.add(inner.substring(start, i).trim());
				ops.add(eq ? c + "=" : String.valueOf(c));
				i += eq ? 1 : 0;
				start = i + 1;
			}
		}
		if (ops.isEmpty()) {
			return null;
		}
		parts.add(inner.substring(start).trim());
		final String unknown = "(-foliojet-unknown: 0)";
		if (parts.size() == 2) {
			if (isName(parts.get(0)) && !isName(parts.get(1))) {
				return feature(parts.get(0), ops.get(0), parts.get(1));
			}
			if (isName(parts.get(1)) && !isName(parts.get(0))) {
				return feature(parts.get(1), flip(ops.get(0)), parts.get(0));
			}
			return unknown;
		}
		if (parts.size() == 3 && isName(parts.get(1)) && !isName(parts.get(0)) && !isName(parts.get(2))) {
			final String a = ops.get(0), b = ops.get(1);
			final boolean less = a.startsWith("<") && b.startsWith("<");
			final boolean greater = a.startsWith(">") && b.startsWith(">");
			if (less || greater) {
				// a < name <= b: name > a and name <= b
				return feature(parts.get(1), flip(a), parts.get(0)) + " and " + feature(parts.get(1), b, parts.get(2));
			}
		}
		return unknown;
	}

	/** One Level 3 feature for "name op value". */
	private static String feature(final String name, final String op, final String value) {
		final String lower = name.toLowerCase(Locale.ROOT);
		if (!lower.equals("width") && !lower.equals("height") && !lower.equals("aspect-ratio") || value.isEmpty()) {
			return "(-foliojet-unknown: 0)";
		}
		final String prefix = switch (op) {
		case ">=" -> "min-";
		case "<=" -> "max-";
		case ">" -> MEDIA_GT;
		case "<" -> MEDIA_LT;
		default -> "";
		};
		return "(" + prefix + lower + ": " + value + ")";
	}

	/** The operator seen from the other side ({@code 400px < width} is {@code width > 400px}). */
	private static String flip(final String op) {
		return switch (op) {
		case "<" -> ">";
		case "<=" -> ">=";
		case ">" -> "<";
		case ">=" -> "<=";
		default -> op;
		};
	}

	private static boolean isName(final String s) {
		if (s.isEmpty() || !isNameStart(s.charAt(0)) || (s.charAt(0) == '-' && s.length() > 1
				&& Character.isDigit(s.charAt(1)))) {
			return false;
		}
		for (int i = 0; i < s.length(); ++i) {
			if (!isNameChar(s.charAt(i))) {
				return false;
			}
		}
		return true;
	}

	/** Escapes the dots of one {@code @layer} prelude (outside strings, comments and escapes). */
	/** The prefix of the pseudo-class {@code :nth()} of {@code @page} becomes for ph-css ({@link #rewritePage}). */
	private static final String PAGE_NTH = "-foliojet-nth-";

	private static final String PAGE_NTH_INVALID = PAGE_NTH + "invalid";

	private static final java.util.regex.Pattern NTH_OF = java.util.regex.Pattern
			.compile("(?is)^(.*?)\\s+of\\s+(-?[_a-z\\u0080-\\uffff][-_a-z0-9\\u0080-\\uffff]*)\\s*$");

	private static final java.util.regex.Pattern NTH_AN_B = java.util.regex.Pattern
			.compile("(?i)^([+-]?\\d*)n(?:\\s*([+-])\\s*(\\d+))?$");

	private static final java.util.regex.Pattern NTH_B = java.util.regex.Pattern.compile("^[+-]?\\d+$");

	/**
	 * {@code @page} selectors' {@code :nth(<An+B> [of <custom-ident>])} (CSS GCPM 3 §3.1, 2026-10-28): ph-css cannot
	 * read them and drops the whole stylesheet. Each becomes {@code :-foliojet-nth-<A>-<B>[-<name>]}, the numbers with
	 * {@code m} for a minus and the name as the hex of its UTF-8 bytes; an argument that is not An+B, or a {@code :nth(}
	 * that does not close, becomes {@code :-foliojet-nth-invalid}, which CSSStyleSheetBuilder warns about and drops
	 * with its selector.
	 */
	static String rewritePage(String prelude) {
		if (indexOfNth(prelude, 0) == -1) {
			return prelude;
		}
		// Comments go: they would hide or split the arguments (selectors read no comments between their tokens)
		if (prelude.contains("/*")) {
			final StringBuilder plain = new StringBuilder(prelude.length());
			for (int k = 0; k < prelude.length();) {
				if (prelude.charAt(k) == '/' && k + 1 < prelude.length() && prelude.charAt(k + 1) == '*') {
					k = commentEnd(prelude, k);
				} else {
					plain.append(prelude.charAt(k++));
				}
			}
			prelude = plain.toString();
		}
		int at = indexOfNth(prelude, 0);
		final StringBuilder out = new StringBuilder(prelude.length());
		int i = 0;
		while (at != -1) {
			out.append(prelude, i, at + 1);
			final int close = prelude.indexOf(')', at + 5);
			if (close == -1) {
				out.append(PAGE_NTH_INVALID);
				return out.toString();
			}
			out.append(encodePageNth(prelude.substring(at + 5, close)));
			i = close + 1;
			at = indexOfNth(prelude, i);
		}
		out.append(prelude, i, prelude.length());
		return out.toString();
	}

	/** The next {@code :nth(} from {@code from}, in any case, without changing the offsets (as a lower-cased copy may). */
	private static int indexOfNth(final String s, final int from) {
		for (int k = from; k + 5 <= s.length(); ++k) {
			if (s.charAt(k) == ':' && s.regionMatches(true, k + 1, "nth(", 0, 4)) {
				return k;
			}
		}
		return -1;
	}

	/** Numbers beyond this many pages select as the limit does (no output has so many): no overflow on the way. */
	private static final long NTH_LIMIT = 1_000_000_000L;

	private static int clamp(final String digits) {
		final String d = digits.startsWith("+") ? digits.substring(1) : digits;
		final boolean negative = d.startsWith("-");
		final String magnitude = negative ? d.substring(1) : d;
		final long v = magnitude.length() > 10 ? NTH_LIMIT : Math.min(NTH_LIMIT, Long.parseLong(magnitude));
		return (int) (negative ? -v : v);
	}

	/** CSS-wide keywords and {@code default} are not custom identifiers (CSS Values 4). */
	private static boolean customIdent(final String name) {
		switch (name.toLowerCase(Locale.ROOT)) {
		case "initial", "inherit", "unset", "revert", "revert-layer", "default":
			return false;
		default:
			return true;
		}
	}

	private static String encodePageNth(final String argument) {
		String anb = argument.trim();
		String of = null;
		final java.util.regex.Matcher ofMatcher = NTH_OF.matcher(anb);
		if (ofMatcher.matches()) {
			anb = ofMatcher.group(1).trim();
			of = ofMatcher.group(2);
			if (!customIdent(of)) {
				return PAGE_NTH_INVALID;
			}
		}
		final int a, b;
		final String l = anb.toLowerCase(Locale.ROOT);
		final java.util.regex.Matcher m;
		if (l.equals("odd")) {
			a = 2;
			b = 1;
		} else if (l.equals("even")) {
			a = 2;
			b = 0;
		} else if ((m = NTH_AN_B.matcher(l)).matches()) {
			final String coefficient = m.group(1);
			a = coefficient.isEmpty() || coefficient.equals("+") ? 1 : coefficient.equals("-") ? -1 : clamp(coefficient);
			b = m.group(2) == null ? 0 : clamp(m.group(2) + m.group(3));
		} else if (NTH_B.matcher(l).matches()) {
			a = 0;
			b = clamp(l);
		} else {
			return PAGE_NTH_INVALID;
		}
		final StringBuilder out = new StringBuilder(PAGE_NTH).append(signed(a)).append('-').append(signed(b));
		if (of != null) {
			out.append('-');
			for (final byte x : of.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
				out.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
			}
		}
		return out.toString();
	}

	private static String signed(final int v) {
		return v < 0 ? "m" + (-(long) v) : String.valueOf(v);
	}

	/** {@code :nth()} written by {@link #rewritePage}, or {@code null} for another pseudo-class (or an invalid one). */
	public static net.zamasoft.foliojet.css.PageRule.Nth decodePageNth(final String pseudo) {
		if (!pseudo.startsWith(PAGE_NTH) || pseudo.equals(PAGE_NTH_INVALID)) {
			return null;
		}
		final String[] parts = pseudo.substring(PAGE_NTH.length()).split("-", 3);
		if (parts.length < 2) {
			return null;
		}
		try {
			final int a = unsigned(parts[0]);
			final int b = unsigned(parts[1]);
			String of = null;
			if (parts.length == 3) {
				final byte[] bytes = new byte[parts[2].length() / 2];
				for (int k = 0; k < bytes.length; ++k) {
					bytes[k] = (byte) Integer.parseInt(parts[2].substring(2 * k, 2 * k + 2), 16);
				}
				of = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
			}
			return new net.zamasoft.foliojet.css.PageRule.Nth(a, b, of);
		} catch (final NumberFormatException e) {
			return null;
		}
	}

	private static int unsigned(final String s) {
		return s.startsWith("m") ? -Integer.parseInt(s.substring(1)) : Integer.parseInt(s);
	}

	/** The pseudo-class as the author wrote it, for a warning ({@code :-foliojet-nth-invalid} back to {@code nth()}). */
	public static String unwritePageNth(final String pseudo) {
		return pseudo.startsWith(PAGE_NTH) ? "nth()" : pseudo;
	}

	private static String rewriteLayer(final String prelude) {
		if (prelude.indexOf('.') == -1) {
			return prelude;
		}
		final StringBuilder out = new StringBuilder(prelude.length() + 8);
		final int n = prelude.length();
		int i = 0;
		while (i < n) {
			final char c = prelude.charAt(i);
			if (c == '/' && i + 1 < n && prelude.charAt(i + 1) == '*') {
				final int end = commentEnd(prelude, i);
				out.append(prelude, i, end);
				i = end;
			} else if (c == '"' || c == '\'') {
				final int end = stringEnd(prelude, i);
				out.append(prelude, i, end);
				i = end;
			} else if (c == '\\') {
				final int end = Math.min(n, i + 2);
				out.append(prelude, i, end);
				i = end;
			} else {
				if (c == '.') {
					out.append('\\');
				}
				out.append(c);
				++i;
			}
		}
		return out.toString();
	}

	/** The index after the prelude: the first "{", ";" or "}" outside parentheses, strings and comments. */
	private static int preludeEnd(final String css, int i) {
		final int n = css.length();
		int depth = 0;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				i = commentEnd(css, i);
				continue;
			}
			if (c == '"' || c == '\'') {
				i = stringEnd(css, i);
				continue;
			}
			if (c == '\\') {
				i += 2;
				continue;
			}
			if (c == '(') {
				++depth;
			} else if (c == ')') {
				if (depth > 0) {
					--depth;
				}
			} else if (depth == 0 && (c == '{' || c == ';' || c == '}')) {
				return i;
			}
			++i;
		}
		return n;
	}

	/** The index after the parenthesis that closes the one at {@code open} (the end when it is not closed). */
	private static int closingParen(final String s, final int open) {
		final int n = s.length();
		int depth = 0;
		int i = open;
		while (i < n) {
			final char c = s.charAt(i);
			// A comma or parenthesis in a comment is not one (2026-12-20: selector(p/*,*/) was read as a list)
			if (s.startsWith("/*", i)) {
				i = commentEnd(s, i);
				continue;
			}
			if (c == '"' || c == '\'') {
				i = stringEnd(s, i);
				continue;
			}
			if (c == '\\') {
				i += 2;
				continue;
			}
			if (c == '(') {
				++depth;
			} else if (c == ')' && --depth == 0) {
				return i + 1;
			}
			++i;
		}
		return n;
	}

	private static boolean hasTopLevelComma(final String s) {
		int depth = 0;
		for (int i = 0; i < s.length(); ++i) {
			final char c = s.charAt(i);
			if (s.startsWith("/*", i)) {
				i = commentEnd(s, i) - 1;
			} else if (c == '"' || c == '\'') {
				i = stringEnd(s, i) - 1;
			} else if (c == '\\') {
				++i;
			} else if (c == '(' || c == '[') {
				++depth;
			} else if (c == ')' || c == ']') {
				--depth;
			} else if (c == ',' && depth == 0) {
				return true;
			}
		}
		return false;
	}

	/** The index after the comment starting at {@code i} (the end when it is not closed). */
	static int commentEnd(final String s, final int i) {
		final int end = s.indexOf("*/", i + 2);
		return end == -1 ? s.length() : end + 2;
	}

	/** The index after the string starting at {@code i} (a newline or the end also ends it). */
	static int stringEnd(final String s, final int i) {
		final char quote = s.charAt(i);
		int j = i + 1;
		while (j < s.length()) {
			final char c = s.charAt(j);
			if (c == '\\') {
				// a backslash before a CRLF continues the string over both
				j += s.startsWith("\r\n", j + 1) ? 3 : 2;
				continue;
			}
			if (c == quote) {
				return j + 1;
			}
			if (c == '\n') {
				return j;
			}
			++j;
		}
		return s.length();
	}

	private static boolean isNameStart(final char c) {
		return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_' || c == '-' || c >= 0x80;
	}

	static boolean isNameChar(final char c) {
		return isNameStart(c) || (c >= '0' && c <= '9');
	}
}
