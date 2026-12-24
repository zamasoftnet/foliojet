package net.zamasoft.foliojet.css.html;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jp.cssj.test.unit.displaylist.IsolationStackingTest;
import junit.framework.TestCase;
import net.zamasoft.foliojet.ua.AbsoluteFontSize;

/**
 * The size attribute of font (2026-12-24): HTML's rules for parsing a legacy font size, and the sizes Chrome 160
 * gives them, 10, 13, 16, 18, 24, 32 and 48px for 1 to 7 at a medium of 16px. Values outside 1 to 7 were ignored
 * ({@code size="8"} and {@code "+7"} left the text at the inherited size), 7 was as large as 6, the signed values
 * had factors of their own, and the keywords x-small, small and large were 12, 14.2 and 19.2px.
 */
public class LegacyFontSizeTest extends TestCase {
	private static AbsoluteFontSize size(final String value) {
		return HTMLStyleUtils.legacyFontSize(value);
	}

	public void testOneToSeven() {
		assertSame(AbsoluteFontSize.X_SMALL, size("1"));
		assertSame(AbsoluteFontSize.SMALL, size("2"));
		assertSame(AbsoluteFontSize.MEDIUM, size("3"));
		assertSame(AbsoluteFontSize.LARGE, size("4"));
		assertSame(AbsoluteFontSize.X_LARGE, size("5"));
		assertSame(AbsoluteFontSize.XX_LARGE, size("6"));
		assertSame(AbsoluteFontSize.XXX_LARGE, size("7"));
	}

	public void testKeptWithinOneToSeven() {
		assertSame(AbsoluteFontSize.X_SMALL, size("0"));
		assertSame(AbsoluteFontSize.XXX_LARGE, size("8"));
		assertSame(AbsoluteFontSize.XXX_LARGE, size("10"));
		assertSame(AbsoluteFontSize.XXX_LARGE, size("07"));
		assertSame(AbsoluteFontSize.XXX_LARGE, size("+4"));
		assertSame(AbsoluteFontSize.XXX_LARGE, size("+7"));
		assertSame(AbsoluteFontSize.XXX_LARGE, size("+07"));
		assertSame(AbsoluteFontSize.X_SMALL, size("-2"));
		assertSame(AbsoluteFontSize.X_SMALL, size("-9"));
	}

	/** A signed value is a step from 3, whatever the size around the element is. */
	public void testSignedIsRelativeToThree() {
		assertSame(AbsoluteFontSize.MEDIUM, size("+0"));
		assertSame(AbsoluteFontSize.MEDIUM, size("-0"));
		assertSame(AbsoluteFontSize.LARGE, size("+1"));
		assertSame(AbsoluteFontSize.X_LARGE, size("+2"));
		assertSame(AbsoluteFontSize.XX_LARGE, size("+3"));
		assertSame(AbsoluteFontSize.SMALL, size("-1"));
	}

	public void testSpaceBeforeAndAnythingAfter() {
		assertSame(AbsoluteFontSize.X_LARGE, size("  +2"));
		assertSame(AbsoluteFontSize.LARGE, size("\t4\n"));
		assertSame(AbsoluteFontSize.X_LARGE, size("5abc"));
		assertSame(AbsoluteFontSize.MEDIUM, size("3px"));
		assertSame(AbsoluteFontSize.MEDIUM, size("3.7"));
		assertSame(AbsoluteFontSize.LARGE, size("+1.5"));
		assertSame(AbsoluteFontSize.X_SMALL, size("1e1"));
	}

	/** A number too large for an int counts as 0, as Chrome has it: the least size, or no step. */
	public void testOverflow() {
		assertSame(AbsoluteFontSize.X_SMALL, size("99999999999"));
		assertSame(AbsoluteFontSize.MEDIUM, size("+99999999999"));
		assertSame(AbsoluteFontSize.MEDIUM, size("-99999999999"));
	}

	public void testNoDigitSaysNothing() {
		assertNull(size(""));
		assertNull(size(" "));
		assertNull(size("abc"));
		assertNull(size("+"));
		assertNull(size("-"));
		assertNull(size("+ 2"));
		assertNull(size("x5"));
		assertNull(size("\uFF17"));
	}

	private static final Pattern FRAME = Pattern
			.compile("(?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	/** The font size of the element, in units of the medium size: the width of its 1em beside 1em of the body. */
	private static double em(final String element) throws Exception {
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head><style>body{margin:0}"
				+ "i,font{display:block;width:1em;height:1pt;background:#000}div{font-size:30pt}"
				+ "</style></head><body><i></i><div>" + element + "</div></body></html>");
		final Matcher m = FRAME.matcher(page);
		assertTrue(page, m.find());
		final double medium = Double.parseDouble(m.group(1));
		assertTrue(page, m.find());
		final double size = Double.parseDouble(m.group(1));
		assertFalse("more than two boxes: " + page, m.find());
		return size / medium;
	}

	private static void assertEm(final double expected, final String element) throws Exception {
		assertEquals(element, expected, em(element), 0.001);
	}

	public void testSizesInAConversion() throws Exception {
		assertEm(10 / 16.0, "<font size='1'></font>");
		assertEm(13 / 16.0, "<font size='2'></font>");
		assertEm(1, "<font size='3'></font>");
		assertEm(18 / 16.0, "<font size='4'></font>");
		assertEm(1.5, "<font size='5'></font>");
		assertEm(2, "<font size='6'></font>");
		assertEm(3, "<font size='7'></font>");
		assertEm(3, "<font size='8'></font>");
		assertEm(10 / 16.0, "<font size='0'></font>");
		// relative to 3, not to the 30pt around it
		assertEm(18 / 16.0, "<font size='+1'></font>");
		assertEm(3, "<font size='+7'></font>");
		assertEm(13 / 16.0, "<font size='-1'></font>");
		assertEm(10 / 16.0, "<font size='-5'></font>");
		// nothing usable: the size around it, 30pt of a 12pt medium
		assertEm(2.5, "<font></font>");
		assertEm(2.5, "<font size='abc'></font>");
		assertEm(2.5, "<font size='+'></font>");
	}

	public void testKeywords() throws Exception {
		assertEm(9 / 16.0, "<i style='font-size:xx-small'></i>");
		assertEm(10 / 16.0, "<i style='font-size:x-small'></i>");
		assertEm(13 / 16.0, "<i style='font-size:small'></i>");
		assertEm(1, "<i style='font-size:medium'></i>");
		assertEm(18 / 16.0, "<i style='font-size:large'></i>");
		assertEm(1.5, "<i style='font-size:x-large'></i>");
		assertEm(2, "<i style='font-size:xx-large'></i>");
		assertEm(3, "<i style='font-size:xxx-large'></i>");
	}
}
