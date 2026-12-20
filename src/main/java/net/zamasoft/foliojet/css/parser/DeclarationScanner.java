package net.zamasoft.foliojet.css.parser;

/** Finds declaration boundaries in the original CSS, before ph-css can tokenize it. */
public final class DeclarationScanner {
	private final String css;
	private final StringBuilder closers = new StringBuilder();
	private int next;

	public DeclarationScanner(final String css) {
		this.css = css;
	}

	/**
	 * The next piece of a style attribute, or null when exhausted. EOF implicitly closes a string or
	 * block, so a trailing var(--name need not lose its value. A semicolon inside it is still data.
	 */
	public String nextInline() {
		final int start = this.next;
		if (start >= this.css.length()) {
			return null;
		}
		final int end = this.find(start, this.css.length(), ";");
		this.next = end + 1;
		final String piece = this.css.substring(start, end);
		return this.closers.isEmpty() ? piece : piece + this.closers.reverse();
	}

	/**
	 * The first delimiter at this level, or end. In a rule, '{' can start a nested rule. In a value
	 * it opens a block, just like '(' and '['. Only the matching closer ends a block, or EOF.
	 */
	int find(int i, final int end, final String delimiters) {
		final String css = this.css;
		this.closers.setLength(0);
		while (i < end) {
			final char c = css.charAt(i);
			if (this.closers.isEmpty() && delimiters.indexOf(c) >= 0) {
				return i;
			}
			if (c == '/' && css.startsWith("/*", i)) {
				i = AtRulePreludeRewriter.commentEnd(css, i);
			} else if (c == '"' || c == '\'') {
				final int open = i;
				i = AtRulePreludeRewriter.stringEnd(css, open);
				if (i == css.length() && (i == open + 1 || css.charAt(i - 1) != c || this.escaped(i - 1))) {
					this.closers.append(c);
				}
			} else if (c == '\\') {
				i += 2;
			} else if (c == '(' && this.isUnquotedUrl(i)) {
				// A raw URL can itself contain /*, brackets and escaped closing parentheses.
				++i;
				while (i < end && css.charAt(i) != ')') {
					i += css.charAt(i) == '\\' ? 2 : 1;
				}
				++i;
			} else {
				switch (c) {
				case '(' -> this.closers.append(')');
				case '[' -> this.closers.append(']');
				case '{' -> this.closers.append('}');
				case ')', ']', '}' -> {
					final int last = this.closers.length() - 1;
					if (last >= 0 && this.closers.charAt(last) == c) {
						this.closers.setLength(last);
					}
				}
				}
				++i;
			}
		}
		return end;
	}

	private boolean escaped(final int index) {
		int i = index;
		while (i > 0 && this.css.charAt(i - 1) == '\\') {
			--i;
		}
		return (index - i) % 2 != 0;
	}

	private boolean isUnquotedUrl(final int open) {
		final String css = this.css;
		if (open < 3 || !css.regionMatches(true, open - 3, "url", 0, 3)
				|| open > 3 && AtRulePreludeRewriter.isNameChar(css.charAt(open - 4))) {
			return false;
		}
		int i = open + 1;
		while (i < css.length() && Character.isWhitespace(css.charAt(i))) {
			++i;
		}
		return i < css.length() && css.charAt(i) != '"' && css.charAt(i) != '\'';
	}
}
