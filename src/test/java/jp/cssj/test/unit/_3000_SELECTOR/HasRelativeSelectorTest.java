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

	/**
	 * In one pass the :has() of an element with nothing in it yet counts as false, and :not(:has()) holds, as for most
	 * elements; but such a guess does not hide the element (2026-12-05: ul:not(:has(> li, > ul, > a)) { display: none }
	 * hid the address list in the footer of courts.go.jp). Two passes know.
	 */
	public void testNotHasOfAnElementWithNothingYet() throws Exception {
		assertEquals("[L1]", shown("ul:not(:has(> li)) { display: none }", "<ul><li>L1</li></ul>", 1).toString());
		// Important declarations of layers are merged again in reverse order
		assertEquals("[L2]", shown("@layer x, y; @layer x { ul:not(:has(> li)) { display: none !important } }"
				+ " @layer y { ul { color: red } }", "<ul><li>L2</li></ul>", 1).toString());
		final String body = "<p>P1</p><p><b>b</b>P2</p>";
		assertEquals("[P1, P2]", shown("p:not(:has(> b)) { display: block }", body, 1).toString());
		assertEquals("[P1]", shown("p:not(:has(> b)) { display: block }", body, 2).toString());
		// Once something has come into an element, it decides, and a closed element is known
		assertEquals("[F1]", shown("div:not(div:has(> i)) p { display: block }", "<div><b>x</b><p>F1</p></div>", 1)
				.toString());
		final String closed = "<div class=\"x\"><i>i</i></div><p>A1</p><div class=\"x\"><b>b</b></div><p>A2</p>";
		assertEquals("[A1]", shown(".x:not(:has(b)) + p { display: block }", closed, 1).toString());
	}
}
