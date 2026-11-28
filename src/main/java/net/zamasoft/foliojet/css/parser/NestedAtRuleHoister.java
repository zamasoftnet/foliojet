package net.zamasoft.foliojet.css.parser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lifts the conditional group rules nested in style rules (CSS Nesting: {@code @media}, {@code @supports},
 * {@code @container}, {@code @layer} blocks) out of them, before ph-css reads the stylesheet (2026-11-28). ph-css 8.2.1
 * reads such a block with nothing in it, and loses what follows it in the same rule as well: the Hatena Developer Blog's
 * theme writes its breakpoints as {@code #blog-title-local { ...; @media (max-width: 1100px) { padding: 10px 0 } ... }},
 * and the page printed its wide-screen header.
 *
 * <p>
 * {@code sel { A; @media Q { B; .c { C } } D }} becomes {@code sel { A } @media Q { sel { B; .c { C } } } sel { D }}:
 * the block goes where it was, its content wrapped in the selector of the rule it was in, and the rule is split round
 * it, so that the source order, and with it the cascade, stays. A block nested deeper is lifted rule by rule, from the
 * inside out ({@code a { b { @media Q { X } } }} becomes {@code @media Q { a { b { X } } }} with the rules around it);
 * the selectors stay relative and are joined as before by {@code CSSStyleSheetBuilder}.
 * </p>
 *
 * <p>
 * Strings, comments, escapes and parentheses are skipped when the blocks are found. A stylesheet whose braces do not
 * balance, or with nothing to lift, is returned as it is, the same instance.
 * </p>
 */
public final class NestedAtRuleHoister {
	private static final Set<String> LIFTED = Set.of("media", "supports", "container", "layer");

	private NestedAtRuleHoister() {
		// utility
	}

	/** A block: what precedes its brace, and its content as text and blocks in order. */
	private static final class Block {
		final String prelude;
		final List<Object> items;

		Block(final String prelude, final List<Object> items) {
			this.prelude = prelude;
			this.items = items;
		}

		String keyword() {
			final String p = this.prelude.trim();
			if (!p.startsWith("@")) {
				return null;
			}
			int end = 1;
			while (end < p.length() && (Character.isLetterOrDigit(p.charAt(end)) || p.charAt(end) == '-')) {
				++end;
			}
			return p.substring(1, end).toLowerCase(Locale.ROOT);
		}

		boolean isStyleRule() {
			return this.keyword() == null;
		}

		boolean isLifted() {
			final String k = this.keyword();
			return k != null && LIFTED.contains(k);
		}
	}

	/** Where the parse stopped, the content read, and whether a block ended with a closing brace. */
	private record Parsed(List<Object> items, int end, boolean closed) {
	}

	/**
	 * @return the stylesheet with the nested conditional group rules lifted, the same instance when there are none
	 */
	public static String hoist(final String css) {
		if (css.indexOf('@') == -1 || css.indexOf('{') == -1) {
			return css;
		}
		final Parsed top = parse(css, 0);
		if (top.closed() || top.end() != css.length()) {
			// a closing brace with no block, or the input ended inside one: leave the sheet to ph-css as written
			return css;
		}
		final boolean[] changed = { false };
		final List<Object> items = flatten(top.items(), changed);
		if (!changed[0]) {
			return css;
		}
		final StringBuilder out = new StringBuilder(css.length() + 64);
		write(items, out);
		return out.toString();
	}

	private static Parsed parse(final String css, final int from) {
		final List<Object> items = new ArrayList<>();
		final int n = css.length();
		int segStart = from, lastStatement = from, paren = 0;
		int i = from;
		while (i < n) {
			final char c = css.charAt(i);
			if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
				final int end = css.indexOf("*/", i + 2);
				i = end < 0 ? n : end + 2;
			} else if (c == '"' || c == '\'') {
				i = stringEnd(css, i);
			} else if (c == '\\') {
				i = Math.min(n, i + 2);
			} else if (c == '(') {
				++paren;
				++i;
			} else if (c == ')') {
				if (paren > 0) {
					--paren;
				}
				++i;
			} else if (paren > 0) {
				++i;
			} else if (c == ';') {
				lastStatement = ++i;
			} else if (c == '{') {
				if (lastStatement > segStart) {
					items.add(css.substring(segStart, lastStatement));
				}
				final String prelude = css.substring(lastStatement, i);
				final Parsed inner = parse(css, i + 1);
				if (!inner.closed()) {
					// the input ended inside the block
					return new Parsed(items, n + 1, false);
				}
				items.add(new Block(prelude, inner.items()));
				i = inner.end();
				segStart = lastStatement = i;
			} else if (c == '}') {
				if (i > segStart) {
					items.add(css.substring(segStart, i));
				}
				return new Parsed(items, i + 1, true);
			} else {
				++i;
			}
		}
		if (n > segStart) {
			items.add(css.substring(segStart, n));
		}
		return new Parsed(items, n, false);
	}

	private static int stringEnd(final String css, final int at) {
		final char quote = css.charAt(at);
		int i = at + 1;
		while (i < css.length()) {
			final char c = css.charAt(i);
			if (c == '\\') {
				i += 2;
			} else if (c == quote || c == '\n') {
				return i + 1;
			} else {
				++i;
			}
		}
		return css.length();
	}

	/** The items with every block's nested conditional group rules lifted. */
	private static List<Object> flatten(final List<Object> items, final boolean[] changed) {
		final List<Object> out = new ArrayList<>(items.size());
		for (final Object item : items) {
			if (item instanceof Block b) {
				out.addAll(transform(b, changed));
			} else {
				out.add(item);
			}
		}
		return out;
	}

	/** What a block becomes in its parent's items. */
	private static List<Object> transform(final Block block, final boolean[] changed) {
		final List<Object> items = flatten(block.items, changed);
		if (!block.isStyleRule()) {
			return List.of(new Block(block.prelude, items));
		}
		boolean any = false;
		for (final Object item : items) {
			any |= item instanceof Block b && b.isLifted();
		}
		if (!any) {
			return List.of(new Block(block.prelude, items));
		}
		changed[0] = true;
		final List<Object> result = new ArrayList<>();
		List<Object> current = new ArrayList<>();
		for (final Object item : items) {
			if (item instanceof Block b && b.isLifted()) {
				if (hasContent(current)) {
					result.add(new Block(block.prelude, current));
				}
				current = new ArrayList<>();
				// the block's content in this rule's selector, which may hold more blocks to lift
				final List<Object> wrapped = new ArrayList<>(transform(new Block(block.prelude, b.items), changed));
				result.add(new Block(b.prelude, wrapped));
			} else {
				current.add(item);
			}
		}
		if (hasContent(current)) {
			result.add(new Block(block.prelude, current));
		}
		return result;
	}

	private static boolean hasContent(final List<Object> items) {
		for (final Object item : items) {
			if (item instanceof Block || !((String) item).isBlank()) {
				return true;
			}
		}
		return false;
	}

	private static void write(final List<Object> items, final StringBuilder out) {
		for (final Object item : items) {
			if (item instanceof Block b) {
				out.append(b.prelude).append('{');
				write(b.items, out);
				out.append('}');
			} else {
				out.append((String) item);
			}
		}
	}
}
