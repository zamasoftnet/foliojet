package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * A rescue slice cuts the page axis only (2026-12-09, real-site round 28, mathgenealogy.org: a 600px float with
 * margin-right: -600px in a narrow inline-table was cut away whole, the main column lost from every page).
 */
public class RescueSliceCrossAxisTest extends TestCase {
	public void testOverflowAcrossTheSliceStaysVisible() throws Exception {
		final StringBuilder paras = new StringBuilder();
		for (int i = 0; i < 80; ++i) {
			paras.append("<p>MAIN").append(i).append("</p>");
		}
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><body><div style='display:inline-block;"
				+ "width:1px'><div style='width:300px'>" + paras + "</div></div></body></html>");
		final int i = page.indexOf("clip=[", page.indexOf("MAIN0"));
		assertTrue(page, i != -1);
		final String[] rect = page.substring(i + 6, page.indexOf(']', i)).split(" ");
		// The text reaches 300px to the right of the 1px box: the clip must not stop at the box.
		assertTrue(page, Double.parseDouble(rect[0]) + Double.parseDouble(rect[2]) > 300);
	}
}
