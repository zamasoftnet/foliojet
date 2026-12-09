package net.zamasoft.foliojet.css.parser;

/**
 * Escapes the digits outside ASCII (the full-width {@code ７}) before ph-css reads the text. For CSS they are name
 * characters like any other code point above U+007F (css-syntax-3 §4.2), so {@code opacity: 0.７} is one invalid
 * declaration and {@code .１a} a class name, but ph-css fails on them and drops the whole stylesheet (2026-12-09,
 * real-site round 27, jqa.jp: one {@code opacity: 0.７} in a hover rule of the 335KB common stylesheet, and the menus and
 * the footer came out as plain lists). Written as {@code \FF17 }, the same code point, they reach the rules as before.
 * Only a digit that would start a token: after a name character ph-css reads it ({@code grid-area: a１}), and an
 * escape there broke the match with the unescaped name elsewhere (review, 2026-12-09).
 *
 * <p>
 * Strings, comments and unquoted {@code url()} are left alone.
 * </p>
 */
public final class NonAsciiDigitEscaper {
	private NonAsciiDigitEscaper() {
		// utility
	}

	/**
	 * @return the text with the digits escaped, the same instance when there are none
	 */
	public static String escape(final String css) {
		final int n = css.length();
		int i = 0;
		while (i < n && !isNonAsciiDigit(css.charAt(i))) {
			++i;
		}
		if (i == n) {
			return css;
		}
		final StringBuilder out = new StringBuilder(n + 16);
		boolean escaped = false;
		i = 0;
		while (i < n) {
			final char c = css.charAt(i);
			int next;
			if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				final int end = css.indexOf("*/", i + 2);
				next = end < 0 ? n : end + 2;
			} else if (c == '"' || c == '\'') {
				next = skipString(css, i);
			} else if (c == '\\') {
				next = Math.min(n, i + 2);
			} else if (c == '(' && i >= 3 && css.regionMatches(true, i - 3, "url", 0, 3)) {
				next = css.indexOf(')', i);
				next = next < 0 ? n : next + 1;
			} else if (isNonAsciiDigit(c) && startsToken(css, i)) {
				out.append('\\').append(Integer.toHexString(c).toUpperCase()).append(' ');
				++i;
				escaped = true;
				continue;
			} else {
				next = i + 1;
			}
			out.append(css, i, next);
			i = next;
		}
		return escaped ? out.toString() : css;
	}

	/** Whether the digit at {@code i} is not inside a name (after a letter, a digit, _, a non-ASCII character or a-). */
	private static boolean startsToken(final String css, final int i) {
		int j = i - 1;
		if (j >= 0 && css.charAt(j) == '-') {
			--j;
		}
		if (j < 0) {
			return true;
		}
		final char p = css.charAt(j);
		return !((p >= 'a' && p <= 'z') || (p >= 'A' && p <= 'Z') || (p >= '0' && p <= '9') || p == '_' || p == '-'
				|| p > 0x7F);
	}

	private static boolean isNonAsciiDigit(final char c) {
		return c > 0x7F && Character.isDigit(c);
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
}
