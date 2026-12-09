package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * An outside marker moves with a list item pulled toward the start by a negative margin (2026-12-09, real-site round
 * 27, medcell.org: {@code li { margin-left: -20px }} left the numbers where they were, over the first letters).
 */
public class MarkerNegativeMarginTest extends TestCase {
	private static double x(final String page, final String text) {
		final Matcher m = Pattern.compile("x=(-?[\\d.]+) y=-?[\\d.]+ Text\\[\"" + Pattern.quote(text)).matcher(page);
		assertTrue(page, m.find());
		return Double.parseDouble(m.group(1));
	}

	public void testMarkerBeforeTheText() throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><body style='font:12px sans-serif'>"
				+ "<ol><li style='margin-left:-20px'>Item</li></ol></body></html>");
		final Matcher m = Pattern.compile("x=(-?[\\d.]+) y=-?[\\d.]+ Text\\[\"1\\.").matcher(page);
		assertTrue(page, m.find());
		final double marker = Double.parseDouble(m.group(1));
		assertTrue(page, marker < x(page, "Item") - 5);
	}
}
