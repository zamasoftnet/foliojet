package net.zamasoft.foliojet.css.parser;

import java.util.List;

import net.zamasoft.foliojet.css.token.CssToken;

/**
 * Keeps the empty value of a custom property ({@code --x: ;}) through ph-css (2026-12-07). The value is valid and is
 * not the same as no value: {@code var(--x, fallback)} gives nothing for it, where an undefined or {@code initial}
 * property gives the fallback. ph-css 8.2.1 drops the declaration. Lightning CSS writes {@code light-dark()} with it:
 * {@code .dark} sets {@code --lightningcss-light: ;} and {@code --lightningcss-dark: initial}, and a colour is
 * {@code var(--lightningcss-light, <light>) var(--lightningcss-dark, <dark>)}. Without the empty value both fallbacks
 * remained, and the first, the light one, was taken: calendly.com's dark footer printed on a pale background, its
 * white links unreadable (round 18).
 *
 * <p>
 * The empty value (white space and comments up to the {@code ;}, the {@code }} or the {@code !important}) becomes the
 * identifier {@link #EMPTY}, which the declaration parser turns back into no tokens ({@link #isEmpty}). Comments,
 * strings and escapes are copied unchanged.
 * </p>
 */
public final class EmptyCustomPropertyRewriter {
	/** What stands for an empty value. */
	public static final String EMPTY = "-cssj-empty-value";

	private EmptyCustomPropertyRewriter() {
		// utility
	}

	/**
	 * @return the text with the empty values marked, the same instance when there are none
	 */
	public static String rewrite(final String css) {
		if (css.indexOf("--") == -1) {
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
				int j = i + 1;
				while (j < n && css.charAt(j) != c && css.charAt(j) != '\n') {
					j += css.charAt(j) == '\\' ? 2 : 1;
				}
				i = Math.min(n, j + 1);
			} else if (c == '\\') {
				i = Math.min(n, i + 2);
			} else if (c == '-' && i + 1 < n && css.charAt(i + 1) == '-' && (i == 0 || !isNameChar(css.charAt(i - 1)))) {
				int j = i + 2;
				while (j < n && (isNameChar(css.charAt(j)) || css.charAt(j) == '\\')) {
					j += css.charAt(j) == '\\' ? 2 : 1;
				}
				j = skipBlank(css, Math.min(j, n));
				if (j < n && css.charAt(j) == ':') {
					final int value = j + 1;
					final int end = skipBlank(css, value);
					if (end == n || css.charAt(end) == ';' || css.charAt(end) == '}' || css.charAt(end) == '!') {
						if (out == null) {
							out = new StringBuilder(n + 32);
						}
						out.append(css, copied, value).append(' ').append(EMPTY).append(' ');
						copied = value;
					}
					i = value;
				} else {
					i = j;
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

	/** Whether the tokens are the mark of an empty value. */
	public static boolean isEmpty(final List<CssToken> tokens) {
		return tokens.size() == 1 && tokens.get(0) instanceof CssToken.Ident ident && ident.is(EMPTY);
	}

	/** The index after the white space and comments from i. */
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

	private static boolean isNameChar(final char c) {
		return Character.isLetterOrDigit(c) || c == '-' || c == '_' || c >= 0x80;
	}
}
