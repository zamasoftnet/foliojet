package net.zamasoft.foliojet.css.parser;

/**
 * Drops a declaration that starts with neither a name nor a hack prefix, after a {@code ;} (2026-12-09, real-site round
 * 26, geology.com). A browser drops just that declaration. ph-css 8.2.1, in a style rule inside {@code @media}, loses
 * the end of the enclosing block instead, and the rules after it become unconditional. geology.com's
 * {@code @media (max-width:568px)} holds {@code body {max-width:400px; width:100%; !important; ...}} followed by
 * {@code #dskmenu, #aside, ... {display:none}}, so the menu and the left column disappeared and the body was 400px
 * wide in the printed page. {@code !important}, {@code !foo} and {@code 12px} after a declaration all do it; a lone
 * one right after the {@code {} and {@code *zoom:1} do not.
 *
 * <p>
 * Removed: after a {@code ;} in a block (not in a string, comment, {@code url()} or parentheses), white space and
 * comments, and then text whose first character starts no name ({@code a-z}, {@code -}, {@code _}, {@code \},
 * non-ASCII) and is not {@code *}, {@code @}, {@code ;} or {@code }}, up to the next {@code ;} or {@code }} at the
 * same level. It is kept when a {@code {} comes first, as that is a nested rule, not a declaration. The statements of
 * the top level ({@code @import}, {@code @layer a;}) are not looked at (codex review).
 * Also removed: a declaration that runs on to a line starting with {@code name:}, having lost its {@code ;}
 * (see {@link #runOnEnd}), and one that starts with {@code *} and a space (see {@link #isSpacedStar}).
 * </p>
 */
public final class JunkDeclarationRemover {
	private JunkDeclarationRemover() {
		// utility
	}

	/**
	 * @return the text without the junk declarations, the same instance when there are none
	 */
	public static String remove(final String css) {
		if (css.indexOf(';') == -1) {
			return css;
		}
		StringBuilder out = null;
		final int n = css.length();
		int copied = 0;
		int parens = 0;
		int depth = 0;
		int i = 0;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				final int end = css.indexOf("*/", i + 2);
				i = end < 0 ? n : end + 2;
			} else if (c == '"' || c == '\'') {
				i = skipString(css, i);
			} else if (c == '\\') {
				i = Math.min(n, i + 2);
			} else if (c == '(' && isUrl(css, i)) {
				i = skipUrl(css, i);
			} else if (c == '(') {
				++parens;
				++i;
			} else if (c == ')') {
				parens = Math.max(0, parens - 1);
				++i;
			} else if (c == '}') {
				parens = 0;
				depth = Math.max(0, depth - 1);
				++i;
			} else if ((c == ';' && parens == 0 && depth > 0) || c == '{') {
				if (c == '{') {
					parens = 0;
					++depth;
				}
				final int start = skipBlank(css, i + 1);
				final int end = start >= n ? -1
						: isSpacedStar(css, start) ? declarationEnd(css, start)
								: isJunkStart(css.charAt(start)) ? (c == ';' ? declarationEnd(css, start) : -1)
										: runOnEnd(css, start);
				if (end == -1) {
					++i;
				} else {
					if (out == null) {
						out = new StringBuilder(n);
					}
					out.append(css, copied, start);
					copied = end;
					i = end;
				}
			} else {
				++i;
			}
		}
		if (out == null) {
			return css;
		}
		return out.append(css, copied, n).toString();
	}

	/**
	 * A declaration that runs on to the next line's {@code name:} has lost its {@code ;} (2026-12-09, real-site round
	 * 28, jra.go.jp: {@code --link-color-hover: #098825} with no {@code ;} in {@code :root}). A browser drops that one
	 * declaration; ph-css 8.2.1 drops every declaration after it in the block, and the site's colors (its green header)
	 * were gone. Only a line that starts with {@code name:} counts: a colon inside a line can be a value's own.
	 *
	 * @return the end of the declaration at {@code i} (as {@link #declarationEnd}) when it runs on, or -1
	 */
	private static int runOnEnd(final String css, final int i) {
		final int end = declarationEnd(css, i);
		if (end == -1) {
			return -1;
		}
		final int colon = topLevel(css, i, end, ':');
		if (colon == -1) {
			return -1;
		}
		for (int j = topLevel(css, colon + 1, end, '\n'); j != -1; j = topLevel(css, j + 1, end, '\n')) {
			int k = j + 1;
			while (k < end && (css.charAt(k) == ' ' || css.charAt(k) == '\t')) {
				++k;
			}
			final int nameStart = k;
			while (k < end && (Character.isLetterOrDigit(css.charAt(k)) || css.charAt(k) == '-'
					|| css.charAt(k) == '_')) {
				++k;
			}
			while (k < end && (css.charAt(k) == ' ' || css.charAt(k) == '\t')) {
				++k;
			}
			if (k > nameStart && k < end && css.charAt(k) == ':' && !Character.isDigit(css.charAt(nameStart))) {
				return end;
			}
		}
		return -1;
	}

	/** The first {@code target} in {@code [i, end)} outside strings, comments, escapes and parentheses, or -1. */
	private static int topLevel(final String css, int i, final int end, final char target) {
		int parens = 0;
		while (i < end) {
			final char c = css.charAt(i);
			if (c == '/' && i + 1 < end && css.charAt(i + 1) == '*') {
				final int e = css.indexOf("*/", i + 2);
				i = e < 0 ? end : e + 2;
			} else if (c == '"' || c == '\'') {
				i = skipString(css, i);
			} else if (c == '\\') {
				i += 2;
			} else if (c == '(' && isUrl(css, i)) {
				i = skipUrl(css, i);
			} else if (c == '(') {
				++parens;
				++i;
			} else if (c == ')') {
				parens = Math.max(0, parens - 1);
				++i;
			} else if (c == target && parens == 0) {
				return i;
			} else {
				++i;
			}
		}
		return -1;
	}

	/**
	 * An IE hack with a space after its {@code *}, here or at the start of a block (2026-12-19, real-site round 71,
	 * providerportal.com: {@code #container {position:absolute; * position:relative; left:0px; top:0px; right:0px}}).
	 * ph-css 8.2.1 also drops the declaration after it, and the page wrapper lost its {@code left:0}. {@code *zoom:1}
	 * is left to ph-css, which drops just that one.
	 */
	private static boolean isSpacedStar(final String css, final int i) {
		if (css.charAt(i) != '*' || i + 1 >= css.length()) {
			return false;
		}
		final char next = css.charAt(i + 1);
		return next == ' ' || next == '\t' || next == '\n' || next == '\r' || next == '\f'
				|| next == '/' && i + 2 < css.length() && css.charAt(i + 2) == '*';
	}

	private static boolean isJunkStart(final char c) {
		return !((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '-' || c == '_' || c == '\\' || c >= 0x80
				|| c == '*' || c == '@' || c == ';' || c == '}');
	}

	/**
	 * @return the position of the {@code ;} or {@code }} that ends the declaration starting at {@code i}, or -1 when a
	 *         {@code {} comes first or the text ends
	 */
	private static int declarationEnd(final String css, int i) {
		final int n = css.length();
		int parens = 0;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				final int end = css.indexOf("*/", i + 2);
				i = end < 0 ? n : end + 2;
			} else if (c == '"' || c == '\'') {
				i = skipString(css, i);
			} else if (c == '\\') {
				i += 2;
			} else if (c == '(' && isUrl(css, i)) {
				i = skipUrl(css, i);
			} else if (c == '(') {
				++parens;
				++i;
			} else if (c == ')') {
				parens = Math.max(0, parens - 1);
				++i;
			} else if (c == '{') {
				return -1;
			} else if (c == '}' || (c == ';' && parens == 0)) {
				return i;
			} else {
				++i;
			}
		}
		return -1;
	}

	/** Whether the {@code (} at {@code i} opens an unquoted {@code url(}. */
	private static boolean isUrl(final String css, final int i) {
		if (i < 3 || !css.regionMatches(true, i - 3, "url", 0, 3)
				|| (i > 3 && (Character.isLetterOrDigit(css.charAt(i - 4)) || css.charAt(i - 4) == '-'))) {
			return false;
		}
		int j = i + 1;
		while (j < css.length() && Character.isWhitespace(css.charAt(j))) {
			++j;
		}
		return j < css.length() && css.charAt(j) != '"' && css.charAt(j) != '\'';
	}

	/** The position after the {@code )} that ends the unquoted {@code url(} at {@code i}. */
	private static int skipUrl(final String css, final int i) {
		final int n = css.length();
		int j = i + 1;
		while (j < n && css.charAt(j) != ')') {
			j += css.charAt(j) == '\\' ? 2 : 1;
		}
		return Math.min(n, j + 1);
	}

	private static int skipString(final String css, final int i) {
		final int n = css.length();
		final char q = css.charAt(i);
		int j = i + 1;
		while (j < n && css.charAt(j) != q && css.charAt(j) != '\n') {
			j += css.charAt(j) == '\\' ? 2 : 1;
		}
		return Math.min(n, j + 1);
	}

	private static int skipBlank(final String css, int i) {
		final int n = css.length();
		while (i < n) {
			final char c = css.charAt(i);
			if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f') {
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
}
