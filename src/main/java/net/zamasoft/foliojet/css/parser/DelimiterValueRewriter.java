package net.zamasoft.foliojet.css.parser;

import java.util.Locale;

/**
 * Rewrites the declarations whose value holds, outside parentheses, a delimiter ph-css cannot read there before ph-css
 * reads them (2026-12-01). ph-css 8.2.1 reads such a value up to the delimiter and then loses the rest of the
 * declaration block together with the end of the enclosing {@code @layer}, {@code @media} or {@code @supports} block:
 * the rules after it in the stylesheet left their layer. daisyUI's {@code .rating} declares
 * {@code --size: var(--size-selector, .25rem) * 6}; every rule after it then stood outside {@code @layer utilities},
 * and its {@code .tab-content { display: none }} won over the layered rule that shows the panel of the checked tab, so
 * every example of its documentation pages vanished. A browser drops the one invalid declaration.
 *
 * <p>
 * The delimiters are {@code * < > ~ | & ^ $ ?}, the backquote, a {@code !} other than the one of
 * {@code !important} and a colon (2026-12-25, round 128: XenForo's {@code --xf-publicLogoUrl: https://...} in
 * {@code :root} cost every variable after it, and a dark forum came out as black text on its dark rows). The
 * {@code ?} wildcards of a unicode-range ({@code U+00??}) are not delimiters (the first form of this rewriter dropped
 * such a range, and the face then covered every character). A custom property whose value holds only {@code *} among
 * them is a product written without calc() (a custom property may hold any tokens; daisyUI and Tailwind write such
 * products and use them in calc()): its value is wrapped in {@code calc()}, which ph-css reads. Any other such
 * declaration is removed, as a browser drops an invalid one; a custom property keeps its name with a value no property
 * takes, as a browser keeps it. A declaration is the text after {@code {}, {@code ;} or {@code }} (or at the start, for
 * a style attribute) up to the next {@code ;} or <code>}</code> outside parentheses and brackets; a text that reaches
 * <code>{</code> first is the prelude of a rule (a selector, a nested rule or an at-rule) and is copied unchanged.
 * Comments, strings, escapes and unquoted {@code url()} are copied unchanged.
 * </p>
 */
public final class DelimiterValueRewriter {
	private DelimiterValueRewriter() {
		// utility
	}

	/**
	 * @return the text with the declarations rewritten, the same instance when there are none
	 */
	public static String rewrite(final String css) {
		final int n = css.length();
		StringBuilder out = null;
		int copied = 0;
		boolean start = true;
		int i = 0;
		while (i < n) {
			if (start) {
				start = false;
				final int from = skipBlank(css, i);
				final int end = findEnd(css, from);
				if (end < n && css.charAt(end) == '{') {
					i = from;
					continue;
				}
				final int colon = nameEnd(css, from, end);
				if (colon != -1) {
					final String rewritten = rewriteDeclaration(css, from, colon, end);
					if (rewritten != null) {
						if (out == null) {
							out = new StringBuilder(n + 16);
						}
						out.append(css, copied, from).append(rewritten);
						copied = end;
					}
					i = end;
					continue;
				}
				i = from;
				continue;
			}
			final int opaque = skipOpaque(css, i);
			if (opaque != -1) {
				i = opaque;
				continue;
			}
			final char c = css.charAt(i);
			if (c == '{' || c == ';' || c == '}') {
				start = true;
			}
			++i;
		}
		return out == null ? css : out.append(css, copied, n).toString();
	}

	/**
	 * @return the declaration rewritten, the empty string to remove it, null to keep it
	 */
	private static String rewriteDeclaration(final String css, final int from, final int colon, final int end) {
		// The value without a trailing !important
		int valueEnd = end;
		String important = "";
		final int bang = topLevelBang(css, colon + 1, end);
		if (bang != -1 && css.substring(bang + 1, end).trim().toLowerCase(Locale.ROOT).equals("important")) {
			valueEnd = bang;
			important = css.substring(bang, end);
		}
		boolean product = false, other = false;
		// A term, then white space or a comment, then a parenthesis block, at the top level (2026-12-20, real-site
		// round 107, foodnavigator.com's --c-button-secondary-color: var (--global-black,)): ph-css loses the rest of
		// the block there too, and the 678 custom properties of its :root after that one were gone, among them the
		// overflow-y: hidden that hid its closed flyout menu. A term is a name, number, string, url(), function or
		// bracket block; a lone - (a difference) and a plain parenthesis block are not, and inside parentheses ph-css
		// reads it.
		boolean term = false, gap = false, openerTerm = false;
		int runStart = -1, runEnd = -1;
		int level = 0;
		int i = colon + 1;
		while (i < valueEnd) {
			final int opaque = skipOpaque(css, i);
			if (opaque != -1) {
				if (level == 0) {
					if (css.startsWith("/*", i)) {
						gap = true;
					} else {
						term = true;
						gap = false;
						runStart = -1;
					}
				}
				i = opaque;
				continue;
			}
			final char c = css.charAt(i);
			if (c == '(' || c == '[') {
				if (level == 0) {
					if (c == '(' && term && gap
							&& !(runStart != -1 && runEnd - runStart == 1 && css.charAt(runStart) == '-')) {
						other = true;
					}
					openerTerm = c == '[' || isNameChar(css.charAt(i - 1));
				}
				++level;
			} else if (c == ')' || c == ']') {
				if (level == 1) {
					term = openerTerm;
					gap = false;
					runStart = -1;
				}
				level = Math.max(0, level - 1);
			} else if (level == 0) {
				if (Character.isWhitespace(c)) {
					gap = true;
				} else if (isNameChar(c) || c == '%' || c == '#' || c == '.') {
					if (!term || gap || runStart == -1) {
						runStart = i;
					}
					runEnd = i + 1;
					term = true;
					gap = false;
				} else {
					term = false;
					gap = false;
					if (c == '*') {
						product = true;
					} else if ("<>~|&^$?`!:".indexOf(c) != -1 && !(c == '?' && inUnicodeRange(css, i))) {
						other = true;
					}
				}
			}
			++i;
		}
		if (!product && !other) {
			return null;
		}
		if (!other && css.startsWith("--", from)) {
			int a = colon + 1, b = valueEnd;
			while (a < b && Character.isWhitespace(css.charAt(a))) {
				++a;
			}
			while (b > a && Character.isWhitespace(css.charAt(b - 1))) {
				--b;
			}
			return css.substring(from, a) + "calc(" + css.substring(a, b) + ")" + css.substring(b, valueEnd) + important;
		}
		if (css.startsWith("--", from)) {
			// A custom property may hold any tokens: a browser keeps it and only the property that substitutes it
			// becomes invalid (unset), so a fallback of var() does not apply. A function no property takes keeps
			// that: removing the declaration made display: var(--x, none) hide its element (2026-12-20, review).
			return css.substring(from, colon + 1) + "-foliojet-invalid()" + important;
		}
		return "";
	}

	/**
	 * Whether the {@code ?} at {@code i} is a wildcard of a unicode-range ({@code U+00??}, {@code u+4??}), which ph-css
	 * reads: hexadecimal digits and wildcards back to a {@code U+} that no name character precedes.
	 */
	private static boolean inUnicodeRange(final String css, final int i) {
		int j = i;
		while (j > 0 && (Character.digit(css.charAt(j - 1), 16) != -1 || css.charAt(j - 1) == '?')) {
			--j;
		}
		return j >= 2 && css.charAt(j - 1) == '+' && (css.charAt(j - 2) == 'U' || css.charAt(j - 2) == 'u')
				&& (j < 3 || !isNameChar(css.charAt(j - 3)));
	}

	/** The index of the first {@code !} outside parentheses in [from, end), -1 when none. */
	private static int topLevelBang(final String css, final int from, final int end) {
		int level = 0;
		int i = from;
		while (i < end) {
			final int opaque = skipOpaque(css, i);
			if (opaque != -1) {
				i = opaque;
				continue;
			}
			final char c = css.charAt(i);
			if (c == '(' || c == '[') {
				++level;
			} else if (c == ')' || c == ']') {
				level = Math.max(0, level - 1);
			} else if (c == '!' && level == 0) {
				return i;
			}
			++i;
		}
		return -1;
	}

	/**
	 * @return the index of the colon after a property name starting at {@code from}, -1 when the text is not a
	 *         declaration
	 */
	private static int nameEnd(final String css, final int from, final int end) {
		int i = from;
		if (i >= end) {
			return -1;
		}
		final char first = css.charAt(i);
		if (!(Character.isLetter(first) || first == '-' || first == '_' || first >= 0x80)) {
			return -1;
		}
		while (i < end && isNameChar(css.charAt(i))) {
			++i;
		}
		// White space and comments may stand between the name and the colon (--x/**/:..., 2026-12-20 review)
		while (i < end) {
			if (Character.isWhitespace(css.charAt(i))) {
				++i;
			} else if (css.startsWith("/*", i)) {
				final int close = css.indexOf("*/", i + 2);
				if (close == -1 || close + 2 > end) {
					return -1;
				}
				i = close + 2;
			} else {
				break;
			}
		}
		return i < end && css.charAt(i) == ':' ? i : -1;
	}

	/**
	 * @return the index of the {@code ;}, <code>}</code> or <code>{</code> ending the text starting at {@code from}
	 *         outside parentheses and brackets, the length when none
	 */
	private static int findEnd(final String css, final int from) {
		final int n = css.length();
		int level = 0;
		int i = from;
		while (i < n) {
			final int opaque = skipOpaque(css, i);
			if (opaque != -1) {
				i = opaque;
				continue;
			}
			final char c = css.charAt(i);
			if (c == '(' || c == '[') {
				++level;
			} else if (c == ')' || c == ']') {
				level = Math.max(0, level - 1);
			} else if (c == '{' || c == '}' || c == ';' && level == 0) {
				return i;
			}
			++i;
		}
		return n;
	}

	/** Skips white space and comments. */
	private static int skipBlank(final String css, int i) {
		final int n = css.length();
		while (i < n) {
			final char c = css.charAt(i);
			if (Character.isWhitespace(c)) {
				++i;
			} else if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				final int end = css.indexOf("*/", i + 2);
				i = end < 0 ? n : end + 2;
			} else {
				break;
			}
		}
		return i;
	}

	/**
	 * @return the end of the comment, string, escape or unquoted {@code url()} starting at {@code i}, -1 when none
	 *         starts there
	 */
	private static int skipOpaque(final String css, final int i) {
		final int n = css.length();
		final char c = css.charAt(i);
		if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
			final int end = css.indexOf("*/", i + 2);
			return end < 0 ? n : end + 2;
		}
		if (c == '"' || c == '\'') {
			// The package's string scanner: an escaped CR LF continues the string (2026-12-24: the copy here ended it at the LF)
			return AtRulePreludeRewriter.stringEnd(css, i);
		}
		if (c == '\\') {
			return Math.min(n, i + 2);
		}
		if ((c == 'u' || c == 'U') && css.regionMatches(true, i, "url(", 0, 4)
				&& (i == 0 || !isNameChar(css.charAt(i - 1)))) {
			int j = i + 4;
			while (j < n && Character.isWhitespace(css.charAt(j))) {
				++j;
			}
			if (j < n && css.charAt(j) != '"' && css.charAt(j) != '\'') {
				final int close = css.indexOf(')', j);
				return close < 0 ? n : close + 1;
			}
		}
		return -1;
	}

	private static boolean isNameChar(final char c) {
		return Character.isLetterOrDigit(c) || c == '-' || c == '_' || c >= 0x80;
	}
}
