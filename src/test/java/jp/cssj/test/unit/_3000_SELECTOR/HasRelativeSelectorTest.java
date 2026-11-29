package jp.cssj.test.unit._3000_SELECTOR;

import static jp.cssj.test.unit._3000_SELECTOR.SiblingPositionAndPassCarryTest.shown;

import junit.framework.TestCase;

/**
 * Relative selectors in {@code :has()} that start with a combinator (2026-11-30, real-site test §22). The argument was
 * refused, and with it the whole rule: MathWorld's print rules, a list of selectors hiding the navigation with one
 * {@code h2:has(+ #WAwidget)} among them, hid nothing. As with a descendant argument, a subject is known in one pass
 * only for the elements after the one that makes it true, and in two passes for all.
 */
public class HasRelativeSelectorTest extends TestCase {
	/** The other selectors of the list are kept. */
	public void testRuleWithARelativeArgumentIsKept() throws Exception {
		final String css = "p.a, p:has(+ .w) { display: block }";
		final String body = "<p class=\"a\">A1</p><p>B1</p><i class=\"w\">w</i><p>C1</p>";
		assertEquals("[A1]", shown(css, body, 1).toString());
		assertEquals("[A1, B1]", shown(css, body, 2).toString());
	}

	/** A child, and not a deeper descendant. */
	public void testChild() throws Exception {
		final String css = ".c:has(> .k) .t { display: block }";
		final String body = "<div class=\"c\"><p class=\"t\">T1</p><b class=\"k\">k</b><p class=\"t\">T2</p></div>"
				+ "<div class=\"c\"><span><b class=\"k\">k</b></span><p class=\"t\">T3</p></div>";
		assertEquals("[T2]", shown(css, body, 1).toString());
		assertEquals("[T1, T2]", shown(css, body, 2).toString());
	}

	/** The next sibling, and any later sibling. */
	public void testSiblings() throws Exception {
		final String body = "<p>P1</p><p>P2</p><i class=\"z\">z</i><p>P3</p>";
		assertEquals("[]", shown("p:has(+ .z) { display: block }", body, 1).toString());
		assertEquals("[P2]", shown("p:has(+ .z) { display: block }", body, 2).toString());
		assertEquals("[P1, P2]", shown("p:has(~ .z) { display: block }", body, 2).toString());
	}

	/** Compounds after the first combinator. */
	public void testChain() throws Exception {
		final String css = "p:has(+ div > .q) { display: block }";
		final String body = "<p>R1</p><div><b class=\"q\">q</b></div><p>R2</p><div><span><b class=\"q\">q</b></span></div>";
		assertEquals("[R1]", shown(css, body, 2).toString());
	}

	/** In one pass a subject is known for the elements after the one that makes it true, as with a descendant. */
	public void testOnePassAfterTheSibling() throws Exception {
		final String css = ".h:has(+ .w) ~ p { display: block }";
		final String body = "<i class=\"h\">h</i><p>Q1</p><i class=\"w\">w</i><p>Q2</p>";
		assertEquals("[]", shown(css, body, 1).toString());
		final String adjacent = "<i class=\"h\">h</i><i class=\"w\">w</i><p>Q3</p>";
		assertEquals("[Q3]", shown(css, adjacent, 1).toString());
	}
}
