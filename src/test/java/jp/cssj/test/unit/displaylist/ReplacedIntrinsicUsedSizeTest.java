package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * A replaced element counts in the intrinsic sizes of what holds it at its used size with its frame, floated or on a
 * line as in the flow (2026-12-24). An absolute width counted as specified, past its max-width: a floated or inline
 * image of width: 100pt; max-width: 50pt made a table cell 100pt wide. One that shrinks with its container (a
 * percentage in its width or max-width) counts as its frame and its absolute min-width, where it counted as nothing
 * and stuck out of a min-content cell. A block image in a shrink-to-fit float keeps both of its margins. The numbers
 * are Chrome's, measured with the same documents in px.
 */
public class ReplacedIntrinsicUsedSizeTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("(?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	/** The container under test is the only box with a background besides the image. */
	private static final String HEAD = "<!DOCTYPE html><html><head><style>"
			+ "body{margin:0;font-size:10pt;line-height:0;width:360pt}"
			+ "table{border-spacing:0}td{padding:0}"
			+ ".c{background:#f00;padding-bottom:10pt}"
			+ "img{height:20pt;background:#00f}"
			+ "</style></head>";

	private static final String VERTICAL_HEAD = "<!DOCTYPE html><html><head><style>"
			+ "html{writing-mode:vertical-rl}body{margin:0;font-size:10pt;line-height:0;height:360pt}"
			+ "table{border-spacing:0}td{padding:0}"
			+ ".c{background:#f00;padding-left:10pt}"
			+ "img{width:20pt;background:#00f}"
			+ "</style></head>";

	private static String img(final String style) {
		return "<img style='" + style
				+ "' src='data:image/gif;base64,R0lGODlhAQABAAAAACH5BAEKAAEALAAAAAABAAEAAAICTAEAOw=='>";
	}

	/** A cell as wide as its content's max-content. */
	private static String maxCell(final String content) {
		return "<table><tr><td class='c'>" + content + "</td></tr></table>";
	}

	/** A cell as wide as its content's min-content. */
	private static String minCell(final String content) {
		return "<table style='width:10pt'><tr><td class='c'>" + content + "</td></tr></table>";
	}

	/**
	 * The width of the container: the first frame painted, before the image inside it (the image cannot be told by its
	 * height: max-width and min-width scale the height with the width).
	 */
	private static double width(final String body) throws Exception {
		final String page = IsolationStackingTest.dump(HEAD + "<body>" + body + "</body></html>");
		final Matcher m = FRAME.matcher(page);
		assertTrue(page, m.find());
		return Double.parseDouble(m.group(1));
	}

	/** In vertical writing: the height of the first frame painted. */
	private static double verticalHeight(final String body) throws Exception {
		final String page = IsolationStackingTest.dump(VERTICAL_HEAD + "<body>" + body + "</body></html>");
		final Matcher m = FRAME.matcher(page);
		assertTrue(page, m.find());
		return Double.parseDouble(m.group(2));
	}

	public void testFloatedImagePastItsMaxWidth() throws Exception {
		// 100pt before
		assertEquals(50, width(maxCell(img("float:left;width:100pt;max-width:50pt"))), 0.01);
		assertEquals(50, width(maxCell(img("float:right;width:100pt;max-width:50pt"))), 0.01);
		// The minimum was the used size already
		assertEquals(50, width(minCell(img("float:left;width:100pt;max-width:50pt"))), 0.01);
	}

	public void testImageOnALinePastItsMaxWidth() throws Exception {
		assertEquals(50, width(maxCell(img("width:100pt;max-width:50pt"))), 0.01);
		assertEquals(50, width(minCell(img("width:100pt;max-width:50pt"))), 0.01);
	}

	public void testFrameAndBoxSizing() throws Exception {
		// The border box is 50pt; the content box is 50pt and the padding comes on top
		assertEquals(50, width(maxCell(
				img("float:left;box-sizing:border-box;width:100pt;max-width:50pt;padding:0 10pt"))), 0.01);
		assertEquals(70, width(maxCell(img("float:left;width:100pt;max-width:50pt;padding:0 10pt"))), 0.01);
		// A negative margin takes room off (the specified 100pt used to win)
		assertEquals(50, width(maxCell(img("float:left;width:100pt;margin-right:-50pt"))), 0.01);
	}

	public void testOtherShrinkToFitContainers() throws Exception {
		final String image = img("float:left;width:100pt;max-width:50pt");
		assertEquals(50, width("<div class='c' style='position:absolute'>" + image + "</div>"), 0.01);
		assertEquals(50, width("<div class='c' style='float:left'>" + image + "</div>"), 0.01);
		assertEquals(50, width("<div style='display:flex'><div class='c' style='flex:none'>" + image + "</div></div>"),
				0.01);
		assertEquals(50, width("<div style='display:grid;grid-template-columns:max-content;justify-content:start'>"
				+ "<div class='c'>" + image + "</div></div>"), 0.01);
		assertEquals(50, width("<table style='table-layout:fixed'><tr><td class='c'>" + image + "</td></tr></table>"),
				0.01);
	}

	public void testMinWidthStillWidens() throws Exception {
		assertEquals(100, width(maxCell(img("float:left;width:50pt;min-width:100pt"))), 0.01);
		assertEquals(100, width(maxCell(img("width:50pt;min-width:100pt"))), 0.01);
		assertEquals(100, width(maxCell(img("float:left;width:100pt"))), 0.01);
	}

	public void testVerticalWriting() throws Exception {
		assertEquals(50, verticalHeight(maxCell(img("float:left;height:100pt;max-height:50pt"))), 0.01);
		assertEquals(50, verticalHeight(maxCell(img("height:100pt;max-height:50pt"))), 0.01);
	}

	public void testPercentageWidthKeepsTheFrameInMinContent() throws Exception {
		// The 40pt of margins: the cell was as narrow as the table's 10pt, and the image stuck out of it
		assertEquals(40, width(minCell(img("display:block;width:50%;margin:0 20pt"))), 0.01);
		assertEquals(40, width(minCell(img("width:50%;margin:0 20pt"))), 0.01);
		assertEquals(40, width(minCell(img("float:left;width:50%;margin:0 20pt"))), 0.01);
		assertEquals(40, width(minCell(img("display:block;width:50%;padding:0 10pt;border:solid #0cc;"
				+ "border-width:0 10pt"))), 0.01);
		// A percentage max-width lets it shrink as well
		assertEquals(40, width(minCell(img("display:block;width:100pt;max-width:50%;margin:0 20pt"))), 0.01);
	}

	public void testPercentageWidthKeepsItsMinWidthInMinContent() throws Exception {
		assertEquals(70, width(minCell(img("display:block;width:50%;min-width:30pt;margin:0 20pt"))), 0.01);
		assertEquals(70, width(minCell(img("width:50%;min-width:30pt;margin:0 20pt"))), 0.01);
		assertEquals(70, width(minCell(img("float:left;width:50%;min-width:30pt;margin:0 20pt"))), 0.01);
		// border-box: the padding is part of the 30pt
		assertEquals(70, width(minCell(
				img("display:block;box-sizing:border-box;width:50%;min-width:30pt;padding:0 10pt;margin:0 20pt"))),
				0.01);
	}

	public void testCalcWithPercentageCountsAsPercentage() throws Exception {
		// As in Chrome: the absolute part of calc() does not count (it did, without the margins: 20pt)
		assertEquals(40, width(minCell(img("display:block;width:calc(20pt + 50%);margin:0 20pt"))), 0.01);
		assertEquals(40, width(minCell(img("width:calc(20pt + 50%);margin:0 20pt"))), 0.01);
	}

	public void testBlockImageInFloatKeepsBothMargins() throws Exception {
		final String open = "<div class='c' style='float:left'>";
		// 120pt before: the end margin was the used one, which the scratch page had taken away
		assertEquals(140, width(open + img("display:block;width:100pt;margin:0 20pt") + "</div>"), 0.01);
		assertEquals(140, width(open + img("display:block;width:100pt;margin:0 30pt 0 10pt") + "</div>"), 0.01);
		assertEquals(120, width(open + img("display:block;width:100pt;margin-right:20pt") + "</div>"), 0.01);
		assertEquals(60, width(open + img("display:block;width:100pt;margin:0 -20pt") + "</div>"), 0.01);
		// Auto margins count as 0: the float was as wide as the page
		assertEquals(100, width(open + img("display:block;width:100pt;margin:0 auto") + "</div>"), 0.01);
		// ... in an inline block and at min-content too
		assertEquals(140, width("<div class='c' style='display:inline-block'>"
				+ img("display:block;width:100pt;margin:0 20pt") + "</div>"), 0.01);
		assertEquals(140, width("<div style='width:10pt'>" + open + img("display:block;width:100pt;margin:0 20pt")
				+ "</div></div>"), 0.01);
	}

	public void testBlockImageInFloatShrinksWithPercentage() throws Exception {
		final String open = "<div style='width:10pt'><div class='c' style='float:left'>";
		assertEquals(40, width(open + img("display:block;width:50%;margin:0 20pt") + "</div></div>"), 0.01);
		assertEquals(40, width(open + img("display:block;width:calc(20pt + 50%);margin:0 20pt") + "</div></div>"),
				0.01);
		assertEquals(70, width(open + img("display:block;width:50%;min-width:30pt;margin:0 20pt") + "</div></div>"),
				0.01);
	}
}
