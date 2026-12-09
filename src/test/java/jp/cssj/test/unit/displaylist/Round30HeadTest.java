package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/** Real-site round 30 (2026-12-09). */
public class Round30HeadTest extends TestCase {
	/**
	 * A noscript in the head does not start the content: the iframe of Google Tag Manager in it sent the style sheets
	 * after it out too late for the root (tkfd.or.jp: the navy of :root's custom property was lost and the white logo
	 * vanished on white).
	 */
	public void testNoscriptInHeadKeepsTheHead() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head>"
				+ "<noscript><iframe src='about:blank' style='display:none'></iframe></noscript>"
				+ "<style>:root{--navy:#03043f} header{background-color:var(--navy);height:50px}</style>"
				+ "</head><body><header>LOGO</header></body></html>");
		assertTrue(page, page.contains("RectFrame"));
	}
}
