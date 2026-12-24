package jp.cssj.test.unit.displaylist;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * A table stands beside floats in the room they leave, as other boxes that establish a formatting context do
 * (2026-12-24). Its wrapper had the whole line: a table beside a left float always fell below it, and one of auto
 * width with more content than fits beside a float fell below a right float too (Bootstrap 3's media object, whose
 * body is a table cell of width: 10000px, put every text under its icon). The numbers are Chrome's, measured with
 * the same documents; lengths are in pt so that the dump reads the same.
 */
public class TableBesideFloatTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private static final String HEAD = "<!DOCTYPE html><html><head><style>"
			+ "body{margin:0;font:10pt/12pt sans-serif;width:360pt}"
			+ ".f{float:left;width:40pt;height:30pt;background:#00f}.r{float:right}"
			+ "table{border-spacing:0;background:#f00}td{padding:0}"
			+ "i{display:inline-block;width:28pt;height:10pt;margin:1pt;vertical-align:top}"
			+ "</style></head>";

	private static final String WORDS_3 = "<i></i><i></i><i></i>";

	private static String words(final int count) {
		return "<i></i>".repeat(count);
	}

	/** x, y, width, height of every painted frame, in painting order. */
	private static List<double[]> frames(final String page) {
		final List<double[]> frames = new ArrayList<>();
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			frames.add(new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
					Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)) });
		}
		return frames;
	}

	/** The frame that is not the 40pt float: the box under test. */
	private static double[] box(final String body) throws Exception {
		return box(HEAD + "<body>" + body + "</body></html>", 40, 30);
	}

	private static double[] box(final String html, final double floatWidth, final double floatHeight) throws Exception {
		final String page = IsolationStackingTest.dump(html);
		double[] found = null;
		for (final double[] frame : frames(page)) {
			if (Math.abs(frame[2] - floatWidth) < 0.01 && Math.abs(frame[3] - floatHeight) < 0.01) {
				continue;
			}
			assertNull("more than one box: " + page, found);
			found = frame;
		}
		assertNotNull(page, found);
		return found;
	}

	private static void assertBox(final double[] box, final double x, final double y, final double width) {
		final String got = "x=" + box[0] + " y=" + box[1] + " w=" + box[2] + " h=" + box[3];
		assertEquals(got, x, box[0], 0.01);
		assertEquals(got, y, box[1], 0.01);
		assertEquals(got, width, box[2], 0.01);
	}

	public void testAutoTableStandsBesideLeftFloat() throws Exception {
		// A short table keeps its content width; a long one takes the room beside the float, not the line
		assertBox(box("<div class='f'></div><table><tr><td>" + WORDS_3 + "</td></tr></table>"), 40, 0, 90);
		assertBox(box("<div class='f'></div><table><tr><td>" + words(30) + "</td></tr></table>"), 40, 0, 320);
	}

	public void testAutoTableBesideRightFloatTakesTheRoom() throws Exception {
		assertBox(box("<div class='f r'></div><table><tr><td>" + words(30) + "</td></tr></table>"), 0, 0, 320);
	}

	public void testMediaObjectBodyStandsBesideItsIcon() throws Exception {
		// Bootstrap 3: .media-body { display: table-cell; width: 10000px } beside .media-left { float: left }
		final String page = IsolationStackingTest.dump(HEAD + "<body><div class='f'></div>"
				+ "<div style='display:table-cell;width:10000pt;background:#f00'>" + words(30) + "</div></body></html>");
		double[] cell = null;
		for (final double[] frame : frames(page)) {
			if (Math.abs(frame[2] - 40) > 0.01) {
				cell = frame;
			}
		}
		assertNotNull(page, cell);
		assertBox(cell, 40, 0, 320);
	}

	public void testSpecifiedWidthDecidesTheFit() throws Exception {
		assertBox(box("<div class='f'></div><table style='width:300pt'><tr><td>" + WORDS_3 + "</td></tr></table>"), 40, 0,
				300);
		// 340pt does not fit in 320pt; a percentage is of the containing block
		assertBox(box("<div class='f'></div><table style='width:340pt'><tr><td>" + WORDS_3 + "</td></tr></table>"), 0, 30,
				340);
		assertBox(box("<div class='f'></div><table style='width:100%'><tr><td>" + WORDS_3 + "</td></tr></table>"), 0, 30,
				360);
		assertBox(box("<div class='f'></div><table style='width:50%'><tr><td>" + WORDS_3 + "</td></tr></table>"), 40, 0,
				180);
	}

	public void testFixedLayout() throws Exception {
		assertBox(box("<div class='f'></div><table style='table-layout:fixed'><tr><td>" + words(30)
				+ "</td></tr></table>"), 40, 0, 320);
		assertBox(box("<div class='f'></div><table style='table-layout:fixed;width:200pt'><tr><td>" + WORDS_3
				+ "</td></tr></table>"), 40, 0, 200);
		assertBox(box("<div class='f'></div><table style='table-layout:fixed;width:340pt'><tr><td>" + WORDS_3
				+ "</td></tr></table>"), 0, 30, 340);
	}

	public void testAlignedInTheRoom() throws Exception {
		assertBox(box("<div class='f'></div><table style='margin:0 auto;width:100pt'><tr><td>" + WORDS_3
				+ "</td></tr></table>"), 150, 0, 100);
		assertBox(box("<div class='f'></div><table style='margin-left:auto;width:100pt'><tr><td>" + WORDS_3
				+ "</td></tr></table>"), 260, 0, 100);
		assertBox(box("<div class='f r'></div><table style='margin-left:auto;width:100pt'><tr><td>" + WORDS_3
				+ "</td></tr></table>"), 220, 0, 100);
	}

	public void testMarginLiesUnderTheFloat() throws Exception {
		// The float pushes the border box: the left margin is under the float, the right one is kept
		assertBox(box("<div class='f'></div><table style='margin:0 20pt'><tr><td>" + words(30) + "</td></tr></table>"), 40,
				0, 300);
		assertBox(box("<div class='f'></div><table style='margin-left:60pt'><tr><td>" + words(30)
				+ "</td></tr></table>"), 60, 0, 300);
		// ... for other boxes that establish a formatting context too (the dump gives margin boxes: the paragraph
		// inside shows the content box)
		final String inside = "<p style='margin:0;background:#f00'>" + words(30) + "</p></div>";
		assertBox(box("<div class='f'></div><div style='overflow:hidden;margin-left:60pt'>" + inside), 60, 0, 300);
		assertBox(box("<div class='f'></div><div style='overflow:hidden;margin-left:20pt'>" + inside), 40, 0, 320);
		assertBox(box("<div class='f'></div><div style='overflow:hidden;width:300pt;margin-left:30pt'>" + inside), 40, 0,
				300);
		assertBox(box("<div class='f'></div><div style='display:flow-root;margin-left:60pt'>" + inside), 60, 0, 300);
	}

	public void testStackedFloats() throws Exception {
		final String page = IsolationStackingTest.dump(HEAD + "<body><div class='f' style='height:20pt'></div>"
				+ "<div class='f' style='clear:left;width:100pt;height:20pt'></div><table><tr><td>" + words(30)
				+ "</td></tr></table></body></html>");
		double[] table = null;
		for (final double[] frame : frames(page)) {
			if (Math.abs(frame[3] - 20) > 0.01) {
				table = frame;
			}
		}
		assertNotNull(page, table);
		// Beside both floats, as wide as the room beside the wider one
		assertBox(table, 100, 0, 260);
	}

	public void testVerticalWriting() throws Exception {
		final String html = "<!DOCTYPE html><html><head><style>"
				+ "html{writing-mode:vertical-rl}body{margin:0;font:10pt/12pt sans-serif;height:360pt}"
				+ ".f{float:left;height:40pt;width:30pt;background:#00f}"
				+ "table{border-spacing:0;background:#f00}td{padding:0}"
				+ "i{display:inline-block;height:28pt;width:10pt;margin:1pt;vertical-align:top}"
				+ "</style></head><body><div class='f'></div><table><tr><td>" + words(30)
				+ "</td></tr></table></body></html>";
		final double[] table = box(html, 30, 40);
		// The line runs downward: the table starts under the float and is as long as the room there
		assertEquals(40, table[1], 0.01);
		assertEquals(320, table[3], 0.01);
	}

	public void testMinWidthOfAutoTable() throws Exception {
		assertBox(box("<table style='min-width:340pt'><tr><td>" + WORDS_3 + "</td></tr></table>"), 0, 0, 340);
		assertBox(box("<table style='min-width:50%'><tr><td>" + WORDS_3 + "</td></tr></table>"), 0, 0, 180);
		// ... and decides the fit beside a float
		assertBox(box("<div class='f'></div><table style='min-width:340pt'><tr><td>" + WORDS_3 + "</td></tr></table>"), 0,
				30, 340);
	}

	public void testBackgroundFillsTheBorderBox() throws Exception {
		// 3 words of 30pt and a line of 12pt. The background covers the outer half of the border spacing as well as the
		// half the cell carries: it covered the content box only
		double[] table = box("<table style='border-spacing:6pt'><tr><td>" + WORDS_3 + "</td></tr></table>");
		assertBox(table, 0, 0, 102);
		assertEquals(24, table[3], 0.01);
		table = box("<div style='display:table;border-spacing:6pt;background:#f00'><div style='display:table-cell'>"
				+ WORDS_3 + "</div></div>");
		assertBox(table, 0, 0, 102);
		assertEquals(24, table[3], 0.01);
		// The width is the border box
		assertBox(box("<table style='border-spacing:6pt;width:200pt'><tr><td>" + WORDS_3 + "</td></tr></table>"), 0, 0,
				200);
	}

	public void testTableStaysOutOfPageFloatBand() throws Exception {
		// A page float keeps a table out of its band as a whole: the wrapper is not narrowed beside a top float that is
		// narrower than the page (narrowed, a table that opens the page lay over the float at the width of the room)
		final double[] table = box(HEAD + "<body><div style='float:top;width:150pt;height:60pt;background:#00f'></div>"
				+ "<table><tr><td>" + words(30) + "</td></tr></table></body></html>", 150, 60);
		assertBox(table, 0, 60, 360);
	}

	public void testBlockImageBesideFloatInBoxThatStartsFurtherIn() throws Exception {
		// The room is counted from the box's own start: the image stood another 50pt to the right
		final String image = "<img style='display:block;width:100pt;height:20pt;background:#f00%s' "
				+ "src='data:image/gif;base64,R0lGODlhAQABAAAAACH5BAEKAAEALAAAAAABAAEAAAICTAEAOw=='>";
		final String open = "<div style='margin-left:50pt;width:310pt'><div class='f'></div>";
		// The dump gives the margin box, which runs from the container's start (50pt) to the image's end: the image is
		// at 90pt, beside the float
		assertBox(box(open + String.format(image, "") + "</div>"), 50, 0, 140);
		// The margin lies under the float
		assertBox(box(open + String.format(image, ";margin-left:30pt") + "</div>"), 50, 0, 140);
		assertBox(box(open + String.format(image, ";margin-left:60pt") + "</div>"), 50, 0, 160);
		// 300pt does not fit in the 270pt beside the float
		assertBox(box(open + String.format(image, ";width:300pt") + "</div>"), 50, 30, 300);
	}

	public void testRuleStandsBesideFloat() throws Exception {
		// overflow: hidden is the rule's default; what it generates shows where its box is
		assertBox(box("<style>hr::before{content:'';display:block;height:6pt;background:#f00}</style><div class='f'></div>"
				+ "<hr style='border:0;height:6pt;margin:4pt 0'>"), 40, 4, 320);
	}
}
