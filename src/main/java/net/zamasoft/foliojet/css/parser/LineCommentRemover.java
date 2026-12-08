package net.zamasoft.foliojet.css.parser;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

/**
 * Drops what a browser drops when a {@code //} appears, which CSS has no comment for (2026-12-09). ph-css 8.2.1 reads
 * {@code //} to the end of the line as a comment, so the rule after it applied: tis-gdv.de's print stylesheet has
 * {@code // #anfang links ausblenden} on the line before {@code a[href^="#"] { display: none !important }}, and every
 * link to a place on the page disappeared from the print (real-site round 24, tis-standard-container-table). In a
 * browser the {@code //} makes the rule's selector invalid, so the rule is dropped. Here, in a list of rules (the top
 * level, @media, @supports, @layer, @container and the like) the rule the {@code //} is in goes, from its start through
 * the end of its block; in a declaration block, the declaration it is in goes, up to the next {@code ;} (or through a
 * block that comes first, or up to the block's end). A {@code //} inside parentheses of a selector (a forgiving
 * {@code :is()} list) and in the value of a custom property is left as it is. Comments, strings, escapes and the
 * contents of url() are copied unchanged.
 */
public final class LineCommentRemover {
	private LineCommentRemover() {
		// utility
	}

	/**
	 * @return the text without the dropped parts, the same instance when nothing is dropped
	 */
	public static String remove(final String css) {
		if (css.indexOf("//") == -1) {
			return css;
		}
		StringBuilder out = null;
		final int n = css.length();
		int copied = 0;
		// true: the block holds rules; false: declarations
		final Deque<Boolean> blocks = new ArrayDeque<>();
		int preludeStart = 0;
		int parens = 0;
		int i = 0;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				i = skipComment(css, i);
			} else if (c == '"' || c == '\'') {
				i = skipString(css, i);
			} else if (c == '\\') {
				i = Math.min(n, i + 2);
			} else if (isUrl(css, i)) {
				i = skipUrl(css, i + 4);
			} else if (c == '/' && i + 1 < n && css.charAt(i + 1) == '/') {
				final boolean rules = blocks.isEmpty() || blocks.peek();
				if (rules ? parens > 0 : css.substring(preludeStart, i).trim().startsWith("--")) {
					// a forgiving selector list drops only its own item; a custom property takes any tokens
					i += 2;
					continue;
				}
				final int end = rules ? ruleEnd(css, i + 2) : declarationEnd(css, i + 2);
				if (out == null) {
					out = new StringBuilder(n);
				}
				// the whole rule or declaration goes, not only the part after the // (codex review: the part before it
				// was joined to the next rule)
				out.append(css, copied, Math.max(copied, preludeStart));
				copied = end;
				i = end;
				preludeStart = end;
				parens = 0;
			} else if (c == '(') {
				++parens;
				++i;
			} else if (c == ')') {
				parens = Math.max(0, parens - 1);
				++i;
			} else if (c == '{') {
				// a conditional rule nested in a style rule holds declarations, as its parent does
				final boolean parentRules = blocks.isEmpty() || blocks.peek();
				blocks.push(parentRules && holdsRules(css.substring(preludeStart, i)));
				++i;
				preludeStart = i;
				parens = 0;
			} else if (c == '}') {
				if (!blocks.isEmpty()) {
					blocks.pop();
				}
				++i;
				preludeStart = i;
				parens = 0;
			} else if (c == ';') {
				++i;
				preludeStart = i;
				parens = 0;
			} else {
				++i;
			}
		}
		if (out == null) {
			return css;
		}
		return out.append(css, copied, n).toString();
	}

	/** Whether the block after {@code prelude} holds rules (a conditional or grouping at-rule) rather than declarations. */
	private static boolean holdsRules(final String prelude) {
		final String p = withoutComments(prelude).trim().toLowerCase(Locale.ROOT);
		if (!p.startsWith("@")) {
			return false;
		}
		return p.startsWith("@media") || p.startsWith("@supports") || p.startsWith("@layer")
				|| p.startsWith("@container") || p.startsWith("@document") || p.startsWith("@-moz-document")
				|| p.startsWith("@scope") || p.startsWith("@starting-style") || p.startsWith("@keyframes")
				|| p.startsWith("@-webkit-keyframes") || p.startsWith("@-moz-keyframes")
				|| p.startsWith("@font-feature-values");
	}

	private static String withoutComments(final String s) {
		if (s.indexOf("/*") == -1) {
			return s;
		}
		final StringBuilder b = new StringBuilder(s.length());
		int i = 0;
		while (i < s.length()) {
			if (s.startsWith("/*", i)) {
				i = skipComment(s, i);
				b.append(' ');
			} else {
				b.append(s.charAt(i++));
			}
		}
		return b.toString();
	}

	/** The index after the next block at this level from {@code from} (the rule the // is in), or where the enclosing block ends. */
	private static int ruleEnd(final String css, final int from) {
		final int n = css.length();
		int i = from;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == '{') {
				return blockEnd(css, i);
			} else if (c == '}') {
				return i;
			} else {
				i = skipToken(css, i);
			}
		}
		return n;
	}

	/** The index after the next ; at this level from {@code from}, after a block that comes first, or at the block's end. */
	private static int declarationEnd(final String css, final int from) {
		final int n = css.length();
		int i = from;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == ';') {
				return i + 1;
			} else if (c == '{') {
				return blockEnd(css, i);
			} else if (c == '}') {
				return i;
			} else {
				i = skipToken(css, i);
			}
		}
		return n;
	}

	/** The index after the } matching the { at {@code open}. */
	private static int blockEnd(final String css, final int open) {
		final int n = css.length();
		int depth = 0;
		int i = open;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == '{') {
				++depth;
				++i;
			} else if (c == '}') {
				++i;
				if (--depth == 0) {
					return i;
				}
			} else {
				i = skipToken(css, i);
			}
		}
		return n;
	}

	/** The index after a comment, string, escape or url() at i, or i + 1. */
	private static int skipToken(final String css, final int i) {
		final char c = css.charAt(i);
		if (c == '"' || c == '\'') {
			return skipString(css, i);
		} else if (c == '\\') {
			return Math.min(css.length(), i + 2);
		} else if (isUrl(css, i)) {
			// codex review: a { in an unquoted url() is not a block
			return skipUrl(css, i + 4);
		} else if (c == '/' && i + 1 < css.length() && css.charAt(i + 1) == '*') {
			return skipComment(css, i);
		}
		return i + 1;
	}

	private static boolean isUrl(final String css, final int i) {
		final char c = css.charAt(i);
		return (c == 'u' || c == 'U') && css.regionMatches(true, i, "url(", 0, 4)
				&& (i == 0 || !isNameChar(css.charAt(i - 1)));
	}

	private static int skipComment(final String css, final int start) {
		final int end = css.indexOf("*/", start + 2);
		return end < 0 ? css.length() : end + 2;
	}

	/** The index after the ) of a url( whose contents start at {@code from}. */
	private static int skipUrl(final String css, final int from) {
		final int n = css.length();
		int i = from;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == ')') {
				return i + 1;
			} else if (c == '"' || c == '\'') {
				i = skipString(css, i);
			} else if (c == '\\') {
				i = Math.min(n, i + 2);
			} else {
				++i;
			}
		}
		return n;
	}

	/** The index after the string starting with the quote at i. */
	private static int skipString(final String css, final int start) {
		final char quote = css.charAt(start);
		final int n = css.length();
		int i = start + 1;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == '\\') {
				// an escaped CR LF continues the string as one newline (codex review)
				i += css.startsWith("\r\n", i + 1) ? 3 : 2;
			} else if (c == quote || c == '\n') {
				return i + 1;
			} else {
				++i;
			}
		}
		return n;
	}

	private static boolean isNameChar(final char c) {
		return Character.isLetterOrDigit(c) || c == '-' || c == '_' || c >= 0x80;
	}
}
