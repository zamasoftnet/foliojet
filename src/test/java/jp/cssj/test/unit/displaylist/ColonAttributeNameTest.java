package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * In HTML an attribute's name is the whole written name, colon and all (2026-12-09, real-site round 32,
 * acxesspring.com: Alpine.js's :data-active="isActive" matched [data-active], and the hidden slides of a carousel
 * showed one over another).
 */
public class ColonAttributeNameTest extends TestCase {
	public void testColonIsPartOfTheName() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head><style>"
				+ "p{display:none}[data-active]{display:block}</style></head><body>"
				+ "<p :data-active='isActive'>AAA</p><p x:data-active='y'>BBB</p><p data-active>CCC</p>"
				+ "</body></html>");
		assertFalse(page, page.contains("AAA"));
		assertFalse(page, page.contains("BBB"));
		assertTrue(page, page.contains("CCC"));
	}
}
