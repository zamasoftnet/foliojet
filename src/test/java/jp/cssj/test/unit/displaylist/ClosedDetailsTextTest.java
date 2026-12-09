package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * The own text of a closed details element is not shown (2026-12-09, real-site round 28, fsharp.github.io:
 * " Evaluates to " beside the hidden code of every closed details was printed).
 */
public class ClosedDetailsTextTest extends TestCase {
	public void testClosedHidesItsText() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><body><details><summary>SUM</summary>"
				+ " LEAK <code>CODE</code> MORE</details><details open><summary>S2</summary> SHOWN</details>"
				+ "<p>AFTER</p></body></html>");
		assertTrue(page, page.contains("SUM"));
		assertTrue(page, page.contains("SHOWN"));
		assertTrue(page, page.contains("AFTER"));
		assertFalse(page, page.contains("LEAK"));
		assertFalse(page, page.contains("MORE"));
	}
}
