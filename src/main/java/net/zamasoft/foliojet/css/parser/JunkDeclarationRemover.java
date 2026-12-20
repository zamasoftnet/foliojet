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
 * A name without a colon at its own level (e.g. {@code color=#555;} or {@code fit-content;}) can cost the whole
 * rule, even at the start of a block (real-site round 83). Drop it there too, leaving at-rules alone.
 * Also removed: a declaration that runs on to a line starting with {@code name:}, having lost its {@code ;}
 * (see {@link #runsOn}), and one that starts with {@code *} and a space (see {@link #isSpacedStar}).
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
		if (css.indexOf('{') == -1) {
			return css;
		}
		final DeclarationScanner scanner = new DeclarationScanner(css);
		StringBuilder out = null;
		final int n = css.length();
		int copied = 0;
		int depth = 0;
		int i = 0;
		while (i < n) {
			if (depth == 0) {
				i = scanner.find(i, n, "{");
				if (i == n) {
					break;
				}
			}
			final char boundary = css.charAt(i++);
			if (boundary == '{') {
				++depth;
			} else if (boundary == '}') {
				--depth;
				if (depth == 0) {
					continue;
				}
			}

			final int start = skipBlank(css, i);
			i = scanner.find(start, n, ";{}");
			if (i == n || i == start) {
				continue;
			}
			final char first = css.charAt(start);
			if (first == '@') {
				continue;
			}
			if (css.charAt(i) == '{' && !css.startsWith("--", start)) {
				continue; // A nested rule, including selectors such as a:hover.
			}
			final int colon = scanner.find(start, i, ":");
			if (css.charAt(i) == '{') {
				if (colon == i) {
					continue;
				}
				// Braced blocks inside a custom property are part of its value.
				i = scanner.find(i, n, ";}");
				if (i == n) {
					break;
				}
			}
			final boolean drop = isSpacedStar(css, start) || (isJunkStart(first) ? boundary == ';'
					: colon == i || runsOn(css, scanner, colon, i));
			if (drop) {
				if (out == null) {
					out = new StringBuilder(n);
				}
				out.append(css, copied, start);
				copied = i;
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
	 */
	private static boolean runsOn(final String css, final DeclarationScanner scanner, final int colon, final int end) {
		for (int j = scanner.find(colon + 1, end, "\n"); j < end; j = scanner.find(j + 1, end, "\n")) {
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
				return true;
			}
		}
		return false;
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
