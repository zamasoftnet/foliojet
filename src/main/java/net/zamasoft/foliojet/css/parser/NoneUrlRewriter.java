package net.zamasoft.foliojet.css.parser;

/**
 * Writes {@code url(none)} as {@code url(./none)} for ph-css (2026-12-07). The value is an ordinary relative URL, the
 * file {@code none} next to the stylesheet, and {@code ./none} is the same URL. ph-css 8.2.1 takes the text
 * {@code none} for a whole CSS url() value ({@code CSSURLHelper.isURLValue}) and {@code CSSURI} throws an
 * IllegalArgumentException, which ended the conversion: nikoli.co.jp's theme has
 * {@code background-image: url(none)}, and its pages failed (round 19, ja-nikoli-sudoku). Quoted and padded forms
 * ({@code url( "none" )}) count, since ph-css trims and unquotes them; comments and strings outside url() are copied
 * unchanged.
 */
public final class NoneUrlRewriter {
	private NoneUrlRewriter() {
		// utility
	}

	/**
	 * @return the text with url(none) rewritten, the same instance when there is none
	 */
	public static String rewrite(final String css) {
		if (css.indexOf("none") == -1) {
			return css;
		}
		StringBuilder out = null;
		final int n = css.length();
		int copied = 0;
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
			} else if ((c == 'u' || c == 'U') && css.regionMatches(true, i, "url(", 0, 4)
					&& (i == 0 || !isNameChar(css.charAt(i - 1)))) {
				final int close = noneUrlEnd(css, i + 4);
				if (close == -1) {
					i += 4;
				} else {
					if (out == null) {
						out = new StringBuilder(n + 16);
					}
					out.append(css, copied, i).append("url(./none)");
					copied = close + 1;
					i = close + 1;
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

	/** The index of the ) of a url() whose value is none, from just after its (, or -1. */
	private static int noneUrlEnd(final String css, final int from) {
		final int n = css.length();
		int i = skipSpace(css, from);
		final String value;
		if (i < n && (css.charAt(i) == '"' || css.charAt(i) == '\'')) {
			final int end = skipString(css, i);
			value = css.substring(i + 1, Math.max(i + 1, end - 1));
			i = end;
		} else {
			final int start = i;
			while (i < n && css.charAt(i) != ')' && !Character.isWhitespace(css.charAt(i))) {
				++i;
			}
			value = css.substring(start, i);
		}
		i = skipSpace(css, i);
		return i < n && css.charAt(i) == ')' && value.trim().equals("none") ? i : -1;
	}

	/** The index after the string starting with the quote at i. */
	private static int skipString(final String css, final int i) {
		final int n = css.length();
		final char quote = css.charAt(i);
		int j = i + 1;
		while (j < n && css.charAt(j) != quote && css.charAt(j) != '\n') {
			j += css.charAt(j) == '\\' ? 2 : 1;
		}
		return Math.min(n, j + 1);
	}

	private static int skipSpace(final String css, int i) {
		while (i < css.length() && Character.isWhitespace(css.charAt(i))) {
			++i;
		}
		return i;
	}

	private static boolean isNameChar(final char c) {
		return Character.isLetterOrDigit(c) || c == '-' || c == '_' || c >= 0x80;
	}
}
