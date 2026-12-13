package jp.cssj.test.unit.displaylist;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.function.Predicate;

import junit.framework.TestCase;
import net.zamasoft.foliojet.css.parser.AtRulePreludeRewriter;

/**
 * {@code @supports selector()} inside {@code @media} (2026-10-09).
 *
 * <p>
 * ph-css cannot read {@code selector()}, {@code font-tech()} or {@code font-format()} in a {@code @supports}
 * condition, and inside an {@code @media} block its error recovery dropped every rule of the block. ja.wikipedia's
 * Vector skin starts an {@code @media screen} block with {@code @supports not selector(:focus-visible)}, so the rule
 * that hides the dropdown menus was lost and every menu printed open. The expected positions are Chrome 151's for
 * {@code files/unittest/3070-AT-RULE/supports-selector-in-media.html} at 794px (px x 0.75).
 * </p>
 */
public class SupportsSelectorTest extends TestCase {
	public void testSameAsChrome() throws Exception {
		final Map<String, double[]> texts = EndTagReopenTest
				.texts("files/unittest/3070-AT-RULE/supports-selector-in-media.html", "supports-selector");
		// selector(:focus-visible) is true, so "not selector(...)" does not hide N ...
		assertAt(texts, "N", 0, 0);
		// ... and the rule after it in the same @media block applies.
		assertFalse("X is hidden by the rule after @supports", texts.containsKey("X"));
		assertFalse("Y is hidden by @supports selector(:focus-visible)", texts.containsKey("Y"));
		// An unknown pseudo-class: false.
		assertAt(texts, "Z", 0, 20);
		// font-tech() is unknown (false), and the rules around it stay.
		assertAt(texts, "V0", 10, 40);
		assertFalse("V is hidden by the rule after @supports font-tech()", texts.containsKey("V"));
		// A selector list is not a <complex-selector>: false.
		assertAt(texts, "L", 0, 60);
		assertAt(texts, "W", 30, 80);
	}

	public void testRewriteKeepsTheRest() {
		final Predicate<String> known = s -> s.equals(":focus-visible");
		assertEquals("@media x{@supports not (-foliojet-supports:1){a{b:c}} .d{e:f}}", AtRulePreludeRewriter
				.rewrite("@media x{@supports not selector(:focus-visible){a{b:c}} .d{e:f}}", known));
		assertEquals("@supports (-foliojet-supports:0) or ((display:grid) and (-foliojet-supports:0)){}",
				AtRulePreludeRewriter.rewrite(
						"@supports selector(:is(a,b)) or ((display:grid) and font-format(woff2)){}", known));
		// Strings, comments and other at-rules are left alone.
		final String untouched = "a::after{content:\"@supports selector(x)\"} /* @supports selector(y) */ @media (x){}";
		assertSame(untouched, AtRulePreludeRewriter.rewrite(untouched, known));
	}

	/**
	 * A declaration condition whose value is {@code true} or {@code false} (2026-12-14): ph-css lexes the words as
	 * keywords, and its error recovery dropped every rule after the condition to the end of the stylesheet.
	 * taylorswift.com bundles SweetAlert2, whose Edge test {@code @supports (-ms-accelerator:true)} came before the
	 * {@code .sr-only} rules, so the text for screen readers printed at the top of the page.
	 */
	public void testBooleanValueKeepsTheRest() throws Exception {
		final File dir = new File("local/supports-boolean-in");
		dir.mkdirs();
		final File html = new File(dir, "input.html");
		Files.writeString(html.toPath(), "<!DOCTYPE html><html><head><style>"
				+ "body{margin:0;font:10px/20px sans-serif}"
				+ "@supports (-ms-accelerator:true){.a{display:none}.b{display:none}}"
				+ ".c{display:none}"
				+ "@supports not (-ms-accelerator:TRUE){.d{display:none}}"
				+ "@supports (--x:false){.e{display:none}}"
				+ "@media all{@supports (foo:false) or (display:grid){.f{display:none}}.g{display:none}}"
				+ "</style></head><body><p>A</p><p class=\"a\">B</p><p class=\"c\">C</p><p class=\"d\">D</p>"
				+ "<p class=\"e\">E</p><p class=\"f\">F</p><p class=\"g\">G</p><p>Z</p></body></html>",
				StandardCharsets.UTF_8);
		final Map<String, double[]> texts = EndTagReopenTest.texts(html.getPath(), "supports-boolean");
		// The condition is false: B shows
		assertTrue("B is drawn: " + texts.keySet(), texts.containsKey("B"));
		// The rules after it apply: C, D (not false), E (a custom property takes any value), F (or) and G
		for (final String hidden : new String[] { "C", "D", "E", "F", "G" }) {
			assertFalse(hidden + " is hidden: " + texts.keySet(), texts.containsKey(hidden));
		}
		assertTrue("Z is drawn", texts.containsKey("Z"));
	}

	public void testRewriteBooleanValues() {
		assertEquals("@supports (-foliojet-supports:0){a{b:c}}",
				AtRulePreludeRewriter.rewrite("@supports (-ms-accelerator:true){a{b:c}}", s -> false));
		assertEquals("@supports not (-foliojet-supports:0) and ( --x : 1 ) or (-foliojet-supports:1){}",
				AtRulePreludeRewriter.rewrite("@supports not ( a /*:*/ : x False ) and ( --x : 1 ) or (--y:true){}",
						s -> false));
		// Other values, strings, names that only contain the words and nested groups are left alone
		final String untouched = "@supports ((display:grid) and (x:\"true\")) or (x:trueish) or (true-x:1)"
				+ " or (x:untrue){a{b:c}}";
		assertSame(untouched, AtRulePreludeRewriter.rewrite(untouched, s -> false));
	}

	private static void assertAt(final Map<String, double[]> texts, final String text, final double xPx,
			final double yPx) {
		final double[] at = texts.get(text);
		assertNotNull(text + " is not drawn: " + texts.keySet(), at);
		assertEquals(text + " x", xPx * 0.75, at[0], 0.5);
		assertEquals(text + " y", yPx * 0.75, at[1], 0.5);
	}
}
