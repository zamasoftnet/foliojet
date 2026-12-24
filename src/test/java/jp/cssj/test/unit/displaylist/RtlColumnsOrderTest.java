package jp.cssj.test.unit.displaylist;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * Columns of right-to-left lines follow each other from the right (2026-12-24, found with the review of the static
 * positions): they went from left to right whatever the direction, so Arabic and Hebrew text in columns was read in
 * the wrong order. Chrome's positions. Two columns of 140pt with a gap of 20pt in 300pt: the first starts at 160pt.
 */
public class RtlColumnsOrderTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:300pt 200pt;margin:0}"
			+ "body{margin:0;font:10pt/10pt monospace}.c{columns:2;column-gap:20pt;column-rule:2pt solid red}"
			+ ".b{height:10pt;background:#ddd}</style></head><body>";

	private static String page(final String body) throws Exception {
		return IntrinsicDumpSupport.pages(HEAD + body + "</body></html>").get(0);
	}

	/** The left edge and the top of the painted box of the given width. */
	private static void assertBox(final String page, final double width, final double x, final double y) {
		for (final double[] frame : IntrinsicDumpSupport.frames(page)) {
			if (Math.abs(frame[2] - width) < 0.01 && frame[3] > 0) {
				assertEquals(page, x, frame[0], 0.01);
				assertEquals(page, y, frame[1], 0.01);
				return;
			}
		}
		fail(width + " in " + page);
	}

	/** Blocks of 10pt, told apart by their widths: tables, whose frame is the painted box alone. */
	private static String blocks(final int from, final int count) {
		final StringBuilder blocks = new StringBuilder();
		for (int i = 0; i < count; ++i) {
			blocks.append("<table class='b' style='border-spacing:0;width:" + (from + i) + "pt'><tr><td></table>");
		}
		return blocks.toString();
	}

	/** Balanced and filled in order: the first column is the right one, its blocks at the right edge of the column. */
	public void testFirstColumnIsTheRightOne() throws Exception {
		for (final String fill : new String[] { "", "height:20pt;column-fill:auto" }) {
			final String page = page("<div class='c' dir='rtl' style='" + fill + "'>" + blocks(31, 4) + "</div>");
			assertBox(page, 31, 300 - 31, 0);
			assertBox(page, 32, 300 - 32, 10);
			assertBox(page, 33, 140 - 33, 0);
			assertBox(page, 34, 140 - 34, 10);
		}
	}

	/** Left-to-right columns stay as they were. */
	public void testLeftToRight() throws Exception {
		final String page = page("<div class='c'>" + blocks(31, 4) + "</div>");
		assertBox(page, 31, 0, 0);
		assertBox(page, 33, 160, 0);
	}

	/** Content of one column (a block, a float, a box without insets): it is the right one. */
	public void testOneColumn() throws Exception {
		final String page = page("<div class='c' dir='rtl' style='height:50pt;column-fill:auto'>" + blocks(31, 1)
				+ "<div class='b' style='float:left;width:40pt'></div>"
				+ "<div class='b' style='position:absolute;width:25pt'></div></div>");
		assertBox(page, 31, 300 - 31, 0);
		assertBox(page, 40, 160, 10);
		assertBox(page, 25, 300 - 25, 10);
	}

	public void testThreeColumns() throws Exception {
		final String page = page("<div class='c' dir='rtl' style='columns:3;column-gap:30pt'>" + blocks(31, 6)
				+ "</div>");
		assertBox(page, 31, 300 - 31, 0);
		assertBox(page, 33, 190 - 33, 0);
		assertBox(page, 35, 80 - 35, 0);
	}

	/** A box without insets in the second column hangs from the right edge of that column. */
	public void testStaticPositionInTheSecondColumn() throws Exception {
		final String page = page("<div class='c' dir='rtl' style='height:20pt;column-fill:auto'>" + blocks(31, 3)
				+ "<div class='b' style='position:absolute;width:25pt'></div></div>");
		assertBox(page, 33, 140 - 33, 0);
		assertBox(page, 25, 140 - 25, 10);
	}

	/** A float and the text beside it, in the second column. */
	public void testFloatInTheSecondColumn() throws Exception {
		final String page = page("<div class='c' dir='rtl' style='height:20pt;column-fill:auto'>" + blocks(31, 2)
				+ "<div class='b' style='float:left;width:40pt'></div>zz</div>");
		assertBox(page, 40, 0, 0);
		final Matcher m = Pattern.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) text logical=\"zz\"").matcher(page);
		assertTrue(page, m.find());
		final double x = Double.parseDouble(m.group(1));
		assertTrue(page, x > 100 && x < 140);
	}

	/** Cut by the page: the next page starts with the right column again. */
	public void testOverPages() throws Exception {
		final List<String> pages = IntrinsicDumpSupport.pages(HEAD.replace("300pt 200pt", "300pt 20pt")
				+ "<div class='c' dir='rtl'>" + blocks(31, 7) + "</div></body></html>");
		assertEquals(pages.toString(), 2, pages.size());
		assertBox(pages.get(0), 31, 300 - 31, 0);
		assertBox(pages.get(0), 33, 140 - 33, 0);
		assertBox(pages.get(1), 35, 300 - 35, 0);
	}
}
