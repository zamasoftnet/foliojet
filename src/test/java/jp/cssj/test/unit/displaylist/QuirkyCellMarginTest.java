package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * In quirks mode the default margins of the first and last child of a table cell are dropped, as browsers do; an
 * author's stay (2026-12-09, real-site round 34, food-info.net: the rules of the E-number tables ran through the text).
 */
public class QuirkyCellMarginTest extends TestCase {
	private static final Pattern TEXT_Y = Pattern.compile("y=([0-9.]+) Text\\[\"([A-Z]+)\"");

	private static double y(final String page, final String text) {
		final Matcher m = TEXT_Y.matcher(page);
		while (m.find()) {
			if (m.group(2).equals(text)) {
				return Double.parseDouble(m.group(1));
			}
		}
		throw new AssertionError(text + " not in\n" + page);
	}

	private static String dump(final String doctype, final String bbbStyle) throws Exception {
		return IsolationStackingTest.dump(doctype + "<html><body><table><tr><td><p>AAA</p></td></tr></table>"
				+ "<table><tr><td><p style='" + bbbStyle + "'>BBB</p></td></tr></table></body></html>");
	}

	public void testQuirksDropsDefaultMargins() throws Exception {
		final double quirks = y(dump("", ""), "AAA"), standards = y(dump("<!DOCTYPE html>", ""), "AAA");
		assertTrue(quirks + " " + standards, quirks < standards - 10);
	}

	public void testAuthorMarginStays() throws Exception {
		final double without = y(dump("", ""), "BBB"), with = y(dump("", "margin-top:20px"), "BBB");
		assertEquals(15, with - without, 0.5);
	}
}
