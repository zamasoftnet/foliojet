package net.zamasoft.foliojet.css.parser;

import java.util.Locale;
import java.util.Set;

/**
 * Takes out the at-rules without a block that CSS does not define, before the stylesheet is parsed (2026-12-05).
 * ph-css 8.2.1 loses the rest of the stylesheet after one, at the top level and inside a style rule alike. Tailwind's
 * {@code @apply} is left in published stylesheets ({@code .main-link h3{@apply pr-[25px]}}): Kyoto's travel site lost
 * every rule after it, and with them its header layout. A browser ignores such a rule and reads on.
 *
 * <p>
 * An at-rule is taken out when it starts a statement or a declaration (after the start, "{", "}" or ";"), its name is
 * not {@code import}, {@code charset}, {@code namespace} or {@code layer}, and its prelude ends with ";" (taken out
 * too), with the "}" of the enclosing block (kept) or with the end of the stylesheet before any "{". At-rules with a
 * block are left as they are. Strings, comments, escapes and brackets in the prelude are skipped.
 * </p>
 */
public final class BlocklessAtRuleRemover {
	/** The at-rules without a block that CSS defines. */
	private static final Set<String> STATEMENTS = Set.of("import", "charset", "namespace", "layer");

	private BlocklessAtRuleRemover() {
		// utility
	}

	/**
	 * @param css a stylesheet
	 * @return the stylesheet without those at-rules, the same instance when there are none
	 */
	public static String remove(final String css) {
		if (css.indexOf('@') == -1) {
			return css;
		}
		StringBuilder out = null;
		final int n = css.length();
		int copied = 0;
		// whether the next token starts a statement or a declaration
		boolean start = true;
		int i = 0;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				i = AtRulePreludeRewriter.commentEnd(css, i);
				continue;
			}
			if (Character.isWhitespace(c)) {
				++i;
				continue;
			}
			if (c == '@' && start) {
				final int end = blocklessEnd(css, i);
				if (end != -1) {
					if (out == null) {
						out = new StringBuilder(n);
					}
					out.append(css, copied, i);
					copied = end;
					i = end;
					continue;
				}
			}
			if (c == '"' || c == '\'') {
				i = AtRulePreludeRewriter.stringEnd(css, i);
				start = false;
			} else if (c == '\\') {
				i += 2;
				start = false;
			} else {
				start = c == '{' || c == '}' || c == ';';
				++i;
			}
		}
		if (out == null) {
			return css;
		}
		return out.append(css, copied, n).toString();
	}

	/**
	 * The index after the at-rule starting at {@code at} when it is one to take out: after its ";", at the "}" that
	 * ends it or at the end; otherwise -1.
	 */
	private static int blocklessEnd(final String css, final int at) {
		final int n = css.length();
		int i = at + 1;
		while (i < n && (AtRulePreludeRewriter.isNameChar(css.charAt(i)) || css.charAt(i) == '\\')) {
			i += css.charAt(i) == '\\' ? 2 : 1;
		}
		if (i == at + 1 || STATEMENTS.contains(css.substring(at + 1, Math.min(i, n)).toLowerCase(Locale.ROOT))) {
			return -1;
		}
		int depth = 0;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				i = AtRulePreludeRewriter.commentEnd(css, i);
				continue;
			}
			if (c == '"' || c == '\'') {
				i = AtRulePreludeRewriter.stringEnd(css, i);
				continue;
			}
			if (c == '\\') {
				i += 2;
				continue;
			}
			if (c == '(' || c == '[') {
				++depth;
			} else if ((c == ')' || c == ']') && depth > 0) {
				--depth;
			} else if (depth == 0) {
				if (c == '{') {
					return -1;
				}
				if (c == ';') {
					return i + 1;
				}
				if (c == '}') {
					return i;
				}
			}
			++i;
		}
		return n;
	}
}
