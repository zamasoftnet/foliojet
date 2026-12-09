package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * Auto margins of an absolute box too wide for its insets are not made negative: the start one is 0 (CSS 2 §10.3.7;
 * 2026-12-09, real-site round 28, boatrace.jp: a 1080px breadcrumb with left: 0; right: 0 was centred off the left
 * edge of the paper).
 */
public class AbsoluteAutoMarginsOverflowTest extends TestCase {
	public void testStartMarginIsZero() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><body style='margin:0'>"
				+ "<div style='position:relative;width:200px;height:50px'><div style='position:absolute;left:0;right:0;"
				+ "width:400px;margin:0 auto'>CRUMB</div></div><div style='position:relative;width:400px;height:50px'>"
				+ "<div style='position:absolute;left:0;right:0;width:200px;margin:0 auto'>MID</div></div></body></html>");
		assertTrue(page, page.contains("x=0.00 y=") && page.indexOf("Text[\"CRUMB\"") != -1);
		final int crumb = page.indexOf("Text[\"CRUMB\"");
		final String line = page.substring(page.lastIndexOf('\n', crumb) + 1, crumb);
		assertTrue(page, line.trim().startsWith("x=0.00 "));
		// Still centred when the margins are not negative
		final int mid = page.indexOf("Text[\"MID\"");
		final String midLine = page.substring(page.lastIndexOf('\n', mid) + 1, mid);
		assertTrue(page, midLine.trim().startsWith("x=75.00 "));
	}

	/** Right to left, the end margin is 0: the box keeps its right edge (review, 2026-12-09). */
	public void testRightToLeftKeepsTheRightEdge() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><body style='margin:0'>"
				+ "<div dir='rtl' style='position:relative;width:200px;height:50px'><div style='position:absolute;left:0;"
				+ "right:0;width:400px;margin:0 auto;background:red'>RTL</div></div></body></html>");
		// The right-aligned text ends at 150pt, the right edge of the container (it ended at 225pt, the box centred)
		assertTrue(page, page.contains("x=128.05 y=0.00 text logical=\"RTL\""));
	}
}
