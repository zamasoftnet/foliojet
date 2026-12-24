package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * In a nested rule, an {@code &} inside a string or after a backslash is text, not the nesting selector
 * (2026-12-24). Every {@code &} of the selector was replaced by the parent, so {@code .x { a[href*="&p="] {...} }}
 * looked for the parent's selector inside the attribute value and never matched: a link to a URL with a query, inside
 * any nested rule. Chrome 160 matches all of these, measured with the same documents. The box under test is 10pt
 * wide and the rule makes it 20pt.
 */
public class NestingSelectorInStringTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("(?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private static final String CSS = "body{margin:0}i{display:block;width:10pt;height:10pt;background:#000}";

	private static boolean applies(final String css, final String body) throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head><style>" + CSS + css
				+ "</style></head><body><div class='x' data-x='&amp;'>" + body + "</div></body></html>");
		final Matcher m = FRAME.matcher(page);
		assertTrue(css + " " + page, m.find());
		final double width = Double.parseDouble(m.group(1));
		assertFalse("more than one box: " + page, m.find());
		return width > 15;
	}

	public void testAmpersandInAttributeString() throws Exception {
		assertTrue(applies(".x { i[data-k*=\"&p=\"] { width:20pt } }", "<i data-k='q?a=1&amp;p=2'></i>"));
		assertTrue(applies(".x { i[data-k=\"A&B\"] { width:20pt } }", "<i data-k='A&amp;B'></i>"));
		assertTrue(applies(".x { i[data-k='&'] { width:20pt } }", "<i data-k='&amp;'></i>"));
		assertTrue(applies(".x { i[data-k=\"&\" i] { width:20pt } }", "<i data-k='&amp;'></i>"));
		assertTrue(applies(".x { i:not([data-k=\"&\"]) { width:20pt } }", "<i data-k='x'></i>"));
		assertFalse(applies(".x { i:not([data-k=\"&\"]) { width:20pt } }", "<i data-k='&amp;'></i>"));
	}

	/** A quote of the other kind and an escaped quote do not end the string. */
	public void testQuotesInsideTheString() throws Exception {
		assertTrue(applies(".x { i[data-k=\"'&\"] { width:20pt } }", "<i data-k=\"'&amp;\"></i>"));
		assertTrue(applies(".x { i[data-k='\"&'] { width:20pt } }", "<i data-k='\"&amp;'></i>"));
		assertTrue(applies(".x { i[data-k=\"a\\\"&\"] { width:20pt } }", "<i data-k='a\"&amp;'></i>"));
	}

	public void testEscapedAmpersand() throws Exception {
		assertTrue(applies(".x { .a\\&b { width:20pt } }", "<i class='a&amp;b'></i>"));
		assertTrue(applies(".x { .a\\26 b { width:20pt } }", "<i class='a&amp;b'></i>"));
		assertTrue(applies(".x { i[data-k=\\&] { width:20pt } }", "<i data-k='&amp;'></i>"));
	}

	/** The real nesting selectors of the same selector are still the parent. */
	public void testNestingSelectorBesideAString() throws Exception {
		assertTrue(applies(".x { & i[data-k='&'] { width:20pt } }", "<i data-k='&amp;'></i>"));
		assertTrue(applies(".x { &[data-x=\"&\"] > i { width:20pt } }", "<i></i>"));
		assertTrue(applies(".x { i[data-k=\"&\"]:is(& i) { width:20pt } }", "<i data-k='&amp;'></i>"));
		assertTrue(applies(".y { .x & i[data-k=\"&\"] { width:20pt } }", "<span class='y'><i data-k='&amp;'></i></span>"));
		assertFalse(applies(".y { & i[data-k=\"&\"] { width:20pt } }", "<i data-k='&amp;'></i>"));
	}

	public void testListsAndDeeperNesting() throws Exception {
		assertTrue(applies(".x { .none, i[data-k=\"&,&\"] { width:20pt } }", "<i data-k='&amp;,&amp;'></i>"));
		assertTrue(applies(".x { i { &[data-k=\"&\"] { width:20pt } } }", "<i data-k='&amp;'></i>"));
		assertTrue(applies(".x { @media all { i[data-k=\"&\"] { width:20pt } } }", "<i data-k='&amp;'></i>"));
	}
}
