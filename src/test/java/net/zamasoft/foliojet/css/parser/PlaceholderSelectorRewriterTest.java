package net.zamasoft.foliojet.css.parser;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.test.unit.displaylist.IsolationStackingTest;
import junit.framework.TestCase;

/**
 * {@link PlaceholderSelectorRewriter} finds its selectors in the stylesheet itself (2026-12-24). It looked for them
 * in a lower-case copy and used the positions on the original; U+0130 (the Turkish capital dotted I) is two chars in
 * lower case, so after one of them, in a comment or a string, every position was one off and the selector was left
 * half replaced: the rule did not apply.
 */
public class PlaceholderSelectorRewriterTest extends TestCase {
	private static final String SHOWN = PlaceholderSelectorRewriter.SHOWN;

	public void testRewritten() {
		assertEquals(".a" + SHOWN + "{color:red}", PlaceholderSelectorRewriter.rewrite(".a:placeholder-shown{color:red}"));
		assertEquals(".a" + SHOWN + "{color:red}", PlaceholderSelectorRewriter.rewrite(".a:PLACEHOLDER-Shown{color:red}"));
		assertEquals(".a::placeholder{color:red}",
				PlaceholderSelectorRewriter.rewrite(".a::-webkit-input-placeholder{color:red}"));
		final String none = ".a:hover{color:red}";
		assertSame(none, PlaceholderSelectorRewriter.rewrite(none));
	}

	public void testAfterACharacterThatGrowsInLowerCase() {
		assertEquals("/* \u0130stanbul */ .b" + SHOWN + "{color:red}",
				PlaceholderSelectorRewriter.rewrite("/* \u0130stanbul */ .b:placeholder-shown{color:red}"));
		assertEquals(".c::after{content:\"\u0130\u0130\"} .c" + SHOWN + "{color:red}",
				PlaceholderSelectorRewriter.rewrite(".c::after{content:\"\u0130\u0130\"} .c:placeholder-shown{color:red}"));
		assertEquals(".\u0130::placeholder{color:red}",
				PlaceholderSelectorRewriter.rewrite(".\u0130::-webkit-input-placeholder{color:red}"));
	}

	public void testStringsAndCommentsAreKept() {
		final String kept = "/* :placeholder-shown */ a::after{content:\":placeholder-shown\"}";
		assertEquals(kept + " .a" + SHOWN + "{}", PlaceholderSelectorRewriter.rewrite(kept + " .a:placeholder-shown{}"));
	}

	/** In a conversion: the input showing its placeholder is 20pt wide, the one with a value stays 10pt. */
	public void testTheRuleApplies() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head><meta charset='utf-8'><style>"
				+ "body{margin:0}input{display:block;width:10pt;height:10pt;border:0;padding:0;margin:0;background:#000}"
				+ "/* \u0130stanbul */ input:placeholder-shown{width:20pt}</style></head><body>"
				+ "<input placeholder='p'><input placeholder='p' value='v'></body></html>");
		final Matcher m = Pattern.compile("(?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]")
				.matcher(page);
		assertTrue(page, m.find());
		assertEquals(page, 20, Double.parseDouble(m.group(1)), 0.01);
		assertTrue(page, m.find());
		assertEquals(page, 10, Double.parseDouble(m.group(1)), 0.01);
	}
}
