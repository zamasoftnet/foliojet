package net.zamasoft.foliojet.css.parser;

import java.util.Locale;
import java.util.Set;

/**
 * Wraps the arguments of math functions that are calculations ({@code clamp(1rem, 0.9rem + 0.5vw, 1.5rem)},
 * {@code min(100% - 2rem, 60ch)}) in {@code calc()} before ph-css reads them (2026-11-30). CSS Values 4 lets each
 * argument of min(), max(), clamp() and the other math functions be a sum or a product as in calc(), but ph-css 8.2.1
 * reads one only inside calc() and drops the declaration, or the custom property holding it. This is how fluid type
 * scales are written (Utopia's output, and the blogs that use it): a blog printed its headings at the inherited size
 * and its paragraphs at 12pt with lines wider than the page, as both the font sizes and the {@code max-width} in
 * {@code ch} of the size were lost.
 *
 * <p>
 * An argument is a calculation when it holds, outside parentheses, a {@code *} or a {@code /}, or a {@code +} or a
 * {@code -} with white space on both sides (CSS requires the space around these two, {@code 1rem+2rem} is two values).
 * Other arguments are copied unchanged, so single values read as before, and math functions nested in arguments or
 * in calc() are rewritten too. Comments, strings, escapes and unquoted {@code url()} are copied unchanged.
 * </p>
 */
public final class MathFunctionArgumentRewriter {
	/** The math functions whose arguments are calculations (the ones {@code CalcValueUtils} evaluates). */
	private static final Set<String> FUNCTIONS = Set.of("min", "max", "clamp", "sqrt", "exp", "sin", "cos", "tan", "pow",
			"log", "hypot", "asin", "acos", "atan", "atan2");

	/** Nested math functions deeper than this are copied unchanged (author-written syntax; a safeguard). */
	private static final int MAX_DEPTH = 32;

	private MathFunctionArgumentRewriter() {
		// utility
	}

	/**
	 * @return the text with the arguments wrapped, the same instance when there are none
	 */
	public static String rewrite(final String css) {
		return rewrite(css, 0);
	}

	private static String rewrite(final String css, final int depth) {
		if (css.indexOf('(') == -1) {
			return css;
		}
		final int n = css.length();
		StringBuilder out = null;
		int copied = 0;
		int i = 0;
		while (i < n) {
			final int opaque = skipOpaque(css, i);
			if (opaque != -1) {
				i = opaque;
				continue;
			}
			if (!isNameChar(css.charAt(i)) || i > 0 && isNameChar(css.charAt(i - 1))) {
				++i;
				continue;
			}
			int j = i;
			while (j < n && isNameChar(css.charAt(j))) {
				++j;
			}
			if (j < n && css.charAt(j) == '(' && depth < MAX_DEPTH
					&& FUNCTIONS.contains(css.substring(i, j).toLowerCase(Locale.ROOT))) {
				final int close = findClose(css, j);
				if (close != -1) {
					final String args = rewriteArguments(css.substring(j + 1, close), depth + 1);
					if (args != null) {
						if (out == null) {
							out = new StringBuilder(n + 32);
						}
						out.append(css, copied, j + 1).append(args).append(')');
						i = copied = close + 1;
						continue;
					}
					// nothing to wrap in the call, nested calls included
					i = close + 1;
					continue;
				}
			}
			i = j;
		}
		return out == null ? css : out.append(css, copied, n).toString();
	}

	/**
	 * @return the arguments with the calculations wrapped, null when nothing changed
	 */
	private static String rewriteArguments(final String args, final int depth) {
		final String nested = rewrite(args, depth);
		boolean changed = nested != args;
		final StringBuilder out = new StringBuilder(nested.length() + 16);
		int start = 0;
		int level = 0;
		int i = 0;
		final int n = nested.length();
		while (i <= n) {
			if (i < n) {
				final int opaque = skipOpaque(nested, i);
				if (opaque != -1) {
					i = opaque;
					continue;
				}
				final char c = nested.charAt(i);
				if (c == '(') {
					++level;
				} else if (c == ')') {
					--level;
				}
				if (c != ',' || level != 0) {
					++i;
					continue;
				}
			}
			final String arg = nested.substring(start, i);
			if (isCalculation(arg)) {
				int from = 0;
				int to = arg.length();
				while (from < to && Character.isWhitespace(arg.charAt(from))) {
					++from;
				}
				while (to > from && Character.isWhitespace(arg.charAt(to - 1))) {
					--to;
				}
				out.append(arg, 0, from).append("calc(").append(arg, from, to).append(')').append(arg, to, arg.length());
				changed = true;
			} else {
				out.append(arg);
			}
			if (i < n) {
				out.append(',');
			}
			start = ++i;
		}
		return changed ? out.toString() : null;
	}

	/** Whether an argument holds an operator outside parentheses. */
	private static boolean isCalculation(final String arg) {
		final int n = arg.length();
		int level = 0;
		int i = 0;
		while (i < n) {
			final int opaque = skipOpaque(arg, i);
			if (opaque != -1) {
				i = opaque;
				continue;
			}
			final char c = arg.charAt(i);
			if (c == '(') {
				++level;
			} else if (c == ')') {
				--level;
			} else if (level == 0) {
				if (c == '*' || c == '/') {
					return true;
				}
				if ((c == '+' || c == '-') && i > 0 && i + 1 < n && Character.isWhitespace(arg.charAt(i - 1))
						&& Character.isWhitespace(arg.charAt(i + 1))) {
					return true;
				}
			}
			++i;
		}
		return false;
	}

	/**
	 * @return the index of the parenthesis closing the one at {@code open}, -1 when it is not closed
	 */
	private static int findClose(final String css, final int open) {
		final int n = css.length();
		int level = 0;
		int i = open;
		while (i < n) {
			final int opaque = skipOpaque(css, i);
			if (opaque != -1) {
				i = opaque;
				continue;
			}
			final char c = css.charAt(i);
			if (c == '(') {
				++level;
			} else if (c == ')' && --level == 0) {
				return i;
			} else if (c == ';' || c == '{' || c == '}') {
				// not closed within the declaration
				return -1;
			}
			++i;
		}
		return -1;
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
			int j = i + 1;
			while (j < n && css.charAt(j) != c && css.charAt(j) != '\n') {
				j += css.charAt(j) == '\\' ? 2 : 1;
			}
			return Math.min(n, j + 1);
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
