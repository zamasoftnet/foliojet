package net.zamasoft.foliojet.css.parser;

import java.util.Locale;

/**
 * Reads the placeholder selectors as selectors COPPER matches, before the stylesheet is parsed (2026-11-28): Chrome's
 * {@code ::-webkit-input-placeholder} as {@code ::placeholder} (CSSElement.PLACEHOLDER), and
 * {@code :placeholder-shown} as an input showing its placeholder, {@link #SHOWN}. The first matched nothing, the
 * second was accepted and matched nothing. Only an input's value attribute is looked at, the value it has in a static
 * document (HTMLStyle.placeholder).
 *
 * <p>
 * Strings and comments are copied as they are. A stylesheet without these selectors is returned unchanged.
 * </p>
 */
public final class PlaceholderSelectorRewriter {
	/** An input showing its placeholder. */
	public static final String SHOWN = ":is(input[placeholder]:not([value]),input[placeholder][value=\"\"])";

	private static final String[][] REWRITES = { //
			{ "::-webkit-input-placeholder", "::placeholder" }, //
			{ ":placeholder-shown", SHOWN } };

	private PlaceholderSelectorRewriter() {
		// utility
	}

	/**
	 * @param css a stylesheet
	 * @return the stylesheet with the placeholder selectors rewritten, the same instance when there are none
	 */
	public static String rewrite(final String css) {
		final String lower = css.toLowerCase(Locale.ROOT);
		if (!lower.contains("-webkit-input-placeholder") && !lower.contains(":placeholder-shown")) {
			return css;
		}
		final StringBuilder out = new StringBuilder(css.length() + 64);
		final int n = css.length();
		boolean changed = false;
		int i = 0;
		outer: while (i < n) {
			final char c = css.charAt(i);
			if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				final int end = css.indexOf("*/", i + 2);
				final int stop = end < 0 ? n : end + 2;
				out.append(css, i, stop);
				i = stop;
				continue;
			}
			if (c == '"' || c == '\'') {
				// The package's string scanner: an escaped CR LF continues the string (2026-12-24: the copy here ended it at the LF)
				final int stop = AtRulePreludeRewriter.stringEnd(css, i);
				out.append(css, i, stop);
				i = stop;
				continue;
			}
			if (c == '\\') {
				final int stop = Math.min(n, i + 2);
				out.append(css, i, stop);
				i = stop;
				continue;
			}
			if (c == ':') {
				for (final String[] rewrite : REWRITES) {
					final String from = rewrite[0];
					final int end = i + from.length();
					// 2026-12-24: compared in the stylesheet itself. The offsets of a lower-cased copy are others
					// after a character whose lower case is longer (U+0130), and the selector was not rewritten.
					if (css.regionMatches(true, i, from, 0, from.length()) && (end >= n || !isNameChar(css.charAt(end)))
							&& (i == 0 || css.charAt(i - 1) != ':')) {
						out.append(rewrite[1]);
						i = end;
						changed = true;
						continue outer;
					}
				}
			}
			out.append(c);
			++i;
		}
		return changed ? out.toString() : css;
	}

	private static boolean isNameChar(final char c) {
		return Character.isLetterOrDigit(c) || c == '-' || c == '_' || c >= 0x80;
	}
}
