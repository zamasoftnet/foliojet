package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * {@code <a name>} is a link target, not an id for selectors (2026-12-09, real-site round 27, tolweb.org:
 * {@code <a name="maincontent">} matched {@code #maincontent:before} and the generated title was printed twice).
 */
public class NameAnchorNotIdTest extends TestCase {
	public void testSelectorMatchesTheIdOnly() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head><style>#mc:before{content:'GEN';"
				+ "display:block}</style></head><body><a name='mc'></a><div id='mc'>Body</div></body></html>");
		final int first = page.indexOf("GEN");
		assertTrue(page, first != -1);
		assertEquals(page, -1, page.indexOf("GEN", first + 1));
	}
}
