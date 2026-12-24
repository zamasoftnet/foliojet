package net.zamasoft.foliojet.css.parser;

import junit.framework.TestCase;

/**
 * A string continued on the next line with a backslash is one string to every rewriter, whatever the newline is: LF,
 * CR LF, CR or FF (2026-12-24). Eight of them had a copy of the string scanner that skipped one char after a
 * backslash, so in a stylesheet with CR LF line ends the string ended at the LF and the rest of it was rewritten as
 * if it were CSS: {@code content: "A\<CR><LF>--x: ;B"} printed {@code --x: -cssj-empty-value ;B}. Now they all use
 * {@link AtRulePreludeRewriter#stringEnd}. An inline style element never showed it, because the HTML parser makes
 * every newline an LF; a linked stylesheet is read as it is.
 */
public class EscapedNewlineInStringTest extends TestCase {
	private static final String[] NEWLINES = { "\r\n", "\n", "\r", "\f" };

	/** A rule whose string holds {@code text} after a continuation. */
	private static String rule(final String newline, final String text) {
		return "a::before{content:\"A\\" + newline + text + "\"}";
	}

	public void testEmptyCustomProperty() {
		for (final String newline : NEWLINES) {
			final String css = rule(newline, "--x: ;B");
			assertEquals(css, EmptyCustomPropertyRewriter.rewrite(css));
			// the declaration after the string is still seen
			final String out = EmptyCustomPropertyRewriter.rewrite(css + " b{--y: ;}");
			assertTrue(out, out.startsWith(css));
			assertFalse(out, out.equals(css + " b{--y: ;}"));
		}
	}

	public void testCustomPropertyName() {
		for (final String newline : NEWLINES) {
			final String css = rule(newline, "--1x:2 B");
			assertEquals(css, CustomPropertyNameRewriter.rewrite(css));
		}
	}

	public void testNoneUrl() {
		for (final String newline : NEWLINES) {
			final String css = rule(newline, " url(none) C");
			assertEquals(css, NoneUrlRewriter.rewrite(css));
		}
	}

	public void testMathFunctionArgument() {
		for (final String newline : NEWLINES) {
			final String css = rule(newline, "min(1px + 2px, 3px) B");
			assertEquals(css, MathFunctionArgumentRewriter.rewrite(css));
		}
	}

	public void testDelimiterValue() {
		for (final String newline : NEWLINES) {
			final String css = rule(newline, ";x:1 * 2;B");
			assertEquals(css, DelimiterValueRewriter.rewrite(css));
		}
	}

	public void testPlaceholderSelector() {
		for (final String newline : NEWLINES) {
			final String css = rule(newline, ":placeholder-shown B");
			assertEquals(css, PlaceholderSelectorRewriter.rewrite(css));
		}
	}

	public void testNonAsciiDigit() {
		for (final String newline : NEWLINES) {
			final String css = rule(newline, " \u0661 B");
			assertEquals(css, NonAsciiDigitEscaper.escape(css));
		}
	}

	public void testNestedAtRule() {
		for (final String newline : NEWLINES) {
			final String css = rule(newline, "} .z { @media print { .h { color: red } } } B");
			assertEquals(css, NestedAtRuleHoister.hoist(css));
		}
	}

	/** A string that is not closed still ends at its line end, so one stray quote does not take the sheet. */
	public void testUnclosedStringEndsAtTheLine() {
		final String out = EmptyCustomPropertyRewriter.rewrite("a{content:\"A}\nb{--y: ;}");
		assertFalse(out, out.equals("a{content:\"A}\nb{--y: ;}"));
	}
}
