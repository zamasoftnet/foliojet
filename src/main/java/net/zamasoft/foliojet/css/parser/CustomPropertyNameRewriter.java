package net.zamasoft.foliojet.css.parser;

/**
 * Renames the custom properties whose name goes on with a digit or a third hyphen ({@code --100dvh}, {@code --1fr},
 * {@code ---tk7PQ}) before ph-css reads them (2026-11-29). CSS allows any name characters after the two hyphens, but ph-css 8.2.1 does not read such a name,
 * and drops every declaration after it in the block: Linear's {@code :root} defines {@code --100dvh} and {@code --1fr}
 * among its 140 custom properties, and all its font sizes ({@code --title-8-size} and the others after them) were
 * lost, so its pages printed every text at the default size. The third hyphen came on 2026-12-25 (measured round 117,
 * affinity.studio): Canva's stylesheets have generated names, some of them {@code ---tk7PQ} or {@code ----lgQg}, and
 * the colors of the dark sections and the font sizes after them in the block were lost, black text on black.
 *
 * <p>
 * {@code --<digit>...} becomes {@code --cssj-name-<digit>...} ({@link #PREFIX}) wherever it stands, in declarations and
 * in {@code var()}, in stylesheets and in style attributes alike, so the names still match one another. Comments,
 * strings, escapes and unquoted {@code url()} are copied unchanged, and so is a {@code --} after a name character
 * ({@code a--1}).
 * </p>
 */
public final class CustomPropertyNameRewriter {
	/** What the two hyphens of a name ph-css does not read become. */
	public static final String PREFIX = "--cssj-name-";

	private CustomPropertyNameRewriter() {
		// utility
	}

	/**
	 * @return the text with the names renamed, the same instance when there are none
	 */
	public static String rewrite(final String css) {
		if (css.indexOf("--") == -1) {
			return css;
		}
		final StringBuilder out = new StringBuilder(css.length() + 32);
		final int n = css.length();
		boolean changed = false;
		int i = 0;
		while (i < n) {
			final char c = css.charAt(i);
			int stop = -1;
			if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				final int end = css.indexOf("*/", i + 2);
				stop = end < 0 ? n : end + 2;
			} else if (c == '"' || c == '\'') {
				// The package's string scanner: an escaped CR LF continues the string (2026-12-24: the copy here ended it at the LF)
				stop = AtRulePreludeRewriter.stringEnd(css, i);
			} else if (c == '\\') {
				stop = Math.min(n, i + 2);
			} else if ((c == 'u' || c == 'U') && css.regionMatches(true, i, "url(", 0, 4)
					&& (i == 0 || !isNameChar(css.charAt(i - 1)))) {
				int j = i + 4;
				while (j < n && Character.isWhitespace(css.charAt(j))) {
					++j;
				}
				if (j < n && css.charAt(j) != '"' && css.charAt(j) != '\'') {
					final int close = css.indexOf(')', j);
					stop = close < 0 ? n : close + 1;
				}
			} else if (c == '-' && i + 2 < n && css.charAt(i + 1) == '-' && isRenamed(css, i + 2)
					&& (i == 0 || !isNameChar(css.charAt(i - 1)))) {
				out.append(PREFIX);
				i += 2;
				changed = true;
				continue;
			}
			if (stop != -1) {
				out.append(css, i, stop);
				i = stop;
			} else {
				out.append(c);
				++i;
			}
		}
		return changed ? out.toString() : css;
	}

	/** Whether ph-css does not read the name whose two hyphens are before {@code i}: a digit, or a hyphen and more. */
	private static boolean isRenamed(final String css, final int i) {
		final char c = css.charAt(i);
		return c >= '0' && c <= '9' || c == '-' && i + 1 < css.length() && isNameChar(css.charAt(i + 1));
	}

	private static boolean isNameChar(final char c) {
		return Character.isLetterOrDigit(c) || c == '-' || c == '_' || c >= 0x80;
	}
}
