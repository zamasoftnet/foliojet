package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * A float's min-content width lies inside the margins, borders and padding of the blocks around it, and in every
 * column of a multi-column block, as the content in the flow does (2026-12-24). It was taken bare: a 100pt float in
 * a block of padding: 0 20pt made a min-content table cell 100pt wide where it needs 140pt, and the float stuck out
 * of the cell by 20pt. The numbers are Chrome's, measured with the same documents in px.
 */
public class FloatMinContentInAncestorsTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("(?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	/** The container under test is red and 10pt higher than its 20pt float, which tells the two frames apart. */
	private static final String HEAD = "<!DOCTYPE html><html><head><style>"
			+ "body{margin:0;font-size:10pt;line-height:0;width:360pt}"
			+ "table{border-spacing:0}td{padding:0}"
			+ ".c{background:#f00;padding-bottom:10pt}"
			+ ".f{float:left;width:100pt;height:20pt;background:#00f}"
			+ "</style></head>";

	private static final String VERTICAL_HEAD = "<!DOCTYPE html><html><head><style>"
			+ "html{writing-mode:vertical-rl}body{margin:0;font-size:10pt;line-height:0;height:360pt}"
			+ "table{border-spacing:0}td{padding:0}"
			+ ".c{background:#f00;padding-left:10pt}"
			+ ".f{float:left;height:100pt;width:20pt;background:#00f}"
			+ "</style></head>";

	private static final String FLOAT = "<div class='f'></div>";

	private static final String IMAGE = "<img class='f' "
			+ "src='data:image/gif;base64,R0lGODlhAQABAAAAACH5BAEKAAEALAAAAAABAAEAAAICTAEAOw=='>";

	/** A cell as wide as its content's min-content. */
	private static String minCell(final String content) {
		return "<table style='width:10pt'><tr><td class='c'>" + content + "</td></tr></table>";
	}

	private static String in(final String style, final String content) {
		return "<div style='" + style + "'>" + content + "</div>";
	}

	/** The line extent of the container: the one frame whose page extent is not the float's 20pt. */
	private static double extent(final String head, final String body, final boolean vertical) throws Exception {
		final String page = IsolationStackingTest.dump(head + "<body>" + body + "</body></html>");
		Double found = null;
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			if (Math.abs(Double.parseDouble(m.group(vertical ? 1 : 2)) - 20) < 0.01) {
				continue;
			}
			assertNull("more than one container: " + page, found);
			found = Double.valueOf(m.group(vertical ? 2 : 1));
		}
		assertNotNull(page, found);
		return found;
	}

	private static double width(final String body) throws Exception {
		return extent(HEAD, body, false);
	}

	public void testPaddingAndMarginAroundTheFloat() throws Exception {
		// 100pt before, each of them
		assertEquals(140, width(minCell(in("padding:0 20pt", FLOAT))), 0.01);
		assertEquals(140, width(minCell(in("padding:0 20pt", IMAGE))), 0.01);
		assertEquals(140, width(minCell(in("margin:0 20pt", IMAGE))), 0.01);
		assertEquals(140, width(minCell(in("padding:0 20pt", "<div class='f' style='float:right'></div>"))), 0.01);
		// Two levels
		assertEquals(140, width(minCell(in("padding:0 10pt", in("margin:0 10pt", IMAGE)))), 0.01);
		// A negative margin takes room off
		assertEquals(60, width(minCell(in("margin:0 -20pt", IMAGE))), 0.01);
	}

	public void testFloatInColumns() throws Exception {
		// One float's width in each column, and the gaps: 100pt before
		assertEquals(200, width(minCell(in("columns:2;column-gap:0", IMAGE))), 0.01);
		assertEquals(220, width(minCell(in("columns:2;column-gap:20pt", IMAGE))), 0.01);
		assertEquals(280, width(minCell(in("columns:2;column-gap:0", in("padding:0 20pt", IMAGE)))), 0.01);
	}

	public void testOtherMinContentContainers() throws Exception {
		final String content = in("padding:0 20pt", FLOAT);
		assertEquals(140, width("<div style='width:10pt;position:relative'><div class='c' style='position:absolute'>"
				+ content + "</div></div>"), 0.01);
		assertEquals(140, width("<div style='display:flex;width:10pt'><div class='c' style='flex:0 1 auto'>" + content
				+ "</div></div>"), 0.01);
		assertEquals(140, width("<div style='display:grid;grid-template-columns:min-content;justify-content:start'>"
				+ "<div class='c'>" + content + "</div></div>"), 0.01);
	}

	public void testVerticalWriting() throws Exception {
		assertEquals(140, extent(VERTICAL_HEAD,
				"<table style='height:10pt'><tr><td class='c'>" + in("padding:20pt 0", FLOAT) + "</td></tr></table>",
				true), 0.01);
	}

	public void testWhatStays() throws Exception {
		// No frame around the float
		assertEquals(100, width(minCell(FLOAT)), 0.01);
		// The max-content had the frames already
		assertEquals(140, width("<table><tr><td class='c'>" + in("padding:0 20pt", FLOAT) + "</td></tr></table>"), 0.01);
		// A percentage padding counts as 0, and a float in a block of fixed width counts as the block
		assertEquals(100, width(minCell(in("padding:0 10%", IMAGE))), 0.01);
		assertEquals(90, width(minCell(in("padding:0 20pt", in("width:50pt", IMAGE)))), 0.01);
	}
}
