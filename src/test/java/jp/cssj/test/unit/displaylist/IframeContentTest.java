package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * The text inside an iframe is not shown; the iframe keeps its box (2026-12-09, real-site round 27, mccoy: a vimeo
 * iframe's "loading=lazy alt=..." was printed in the empty player).
 */
public class IframeContentTest extends TestCase {
	public void testTextHidden() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><body><p>BEFORE</p>"
				+ "<iframe src='x.html' width='300' height='100'>FALLBACK</iframe><p>AFTER</p></body></html>");
		assertTrue(page, page.contains("BEFORE"));
		assertTrue(page, page.contains("AFTER"));
		assertFalse(page, page.contains("FALLBACK"));
		assertTrue(page, page.contains("w=229.00 h=79.00]"));
	}
}
