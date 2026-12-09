package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * A table that does not fit beside a right float moves below it, also in a box that starts to the right of the page
 * edge (2026-12-09, real-site round 27, moonblink.info: the room beside the float was measured from the page edge
 * instead of from the box with its 180px left margin, so the timings table "fitted" and ran under the float).
 */
public class TableBesideEndFloatTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	public void testMovesBelowTheFloat() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><body style='margin:0;font:12px sans-serif'>"
				+ "<div style='margin-left:420px;width:300px'>"
				+ "<div style='float:right;width:150px;height:200px;background:#cfc'></div>"
				+ "<table style='background:#fcc;border-spacing:0'><tr><td style='height:40px'>"
				+ "Partial&nbsp;eclipse&nbsp;began:&nbsp;15:42:07&nbsp;UT</td></tr></table></div></body></html>");
		double floatEnd = Double.NaN, tableStart = Double.NaN;
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			final double y = Double.parseDouble(m.group(2)), h = Double.parseDouble(m.group(4));
			if (h == 150.0) {
				floatEnd = y + h;
			} else if (h == 30.0) {
				tableStart = y;
			}
		}
		assertFalse(page, Double.isNaN(floatEnd) || Double.isNaN(tableStart));
		assertTrue(page, tableStart >= floatEnd - 0.01);
	}
}
