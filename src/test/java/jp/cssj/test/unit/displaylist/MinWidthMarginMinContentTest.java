package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * A block's min-width counts in its container's min-content with the block's margins, as its width does
 * (2026-12-24). They were left out: a block of min-width: 100pt; margin: 0 20pt made a min-content table cell 100pt
 * wide where it needs 140pt, and the block stuck out of the cell by 20pt. The numbers are Chrome's, measured with
 * the same documents in px.
 */
public class MinWidthMarginMinContentTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("(?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	/** The container under test is red and 10pt higher than its 20pt block, which tells the two frames apart. */
	private static final String HEAD = "<!DOCTYPE html><html><head><style>"
			+ "body{margin:0;font-size:10pt;line-height:0;width:360pt}"
			+ "table{border-spacing:0}td{padding:0}"
			+ ".c{background:#f00;padding-bottom:10pt}"
			+ ".b{height:20pt;background:#00f}"
			+ "</style></head>";

	private static final String VERTICAL_HEAD = "<!DOCTYPE html><html><head><style>"
			+ "html{writing-mode:vertical-rl}body{margin:0;font-size:10pt;line-height:0;height:360pt}"
			+ "table{border-spacing:0}td{padding:0}"
			+ ".c{background:#f00;padding-left:10pt}"
			+ ".b{width:20pt;background:#00f}"
			+ "</style></head>";

	private static String block(final String style) {
		return "<div class='b' style='" + style + "'></div>";
	}

	/** A cell as wide as its content's min-content. */
	private static String minCell(final String content) {
		return "<table style='width:10pt'><tr><td class='c'>" + content + "</td></tr></table>";
	}

	/** The line extent of the container: the one frame whose page extent is not the block's 20pt. */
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

	public void testMarginsAroundMinWidth() throws Exception {
		// 100pt before
		assertEquals(140, width(minCell(block("min-width:100pt;margin:0 20pt"))), 0.01);
		// 120pt before: the border and padding counted, the margins did not
		assertEquals(140, width(minCell(
				block("min-width:100pt;margin:0 10pt;padding:0 5pt;border:solid #0cc;border-width:0 5pt"))), 0.01);
		// border-box: the padding is part of the 100pt
		assertEquals(140, width(minCell(
				block("box-sizing:border-box;min-width:100pt;padding:0 10pt;margin:0 20pt"))), 0.01);
		// A negative margin takes room off
		assertEquals(60, width(minCell(block("min-width:100pt;margin:0 -20pt"))), 0.01);
	}

	public void testInsideAnotherBlockAndRightToLeft() throws Exception {
		assertEquals(140, width(minCell("<div style='padding:0 10pt'>" + block("min-width:80pt;margin:0 20pt")
				+ "</div>")), 0.01);
		assertEquals(140, width(minCell("<div style='direction:rtl'>" + block("min-width:100pt;margin:0 30pt 0 10pt")
				+ "</div>")), 0.01);
	}

	public void testOtherMinContentContainers() throws Exception {
		final String content = block("min-width:100pt;margin:0 20pt");
		assertEquals(140, width("<div style='width:10pt;position:relative'><div class='c' style='position:absolute'>"
				+ content + "</div></div>"), 0.01);
		assertEquals(140, width("<div style='display:flex;width:10pt'><div class='c' style='flex:0 1 auto'>" + content
				+ "</div></div>"), 0.01);
		assertEquals(140, width("<div style='display:grid;grid-template-columns:min-content;justify-content:start'>"
				+ "<div class='c'>" + content + "</div></div>"), 0.01);
	}

	public void testVerticalWriting() throws Exception {
		assertEquals(140, extent(VERTICAL_HEAD, "<table style='height:10pt'><tr><td class='c'>"
				+ "<div class='b' style='min-height:100pt;margin:20pt 0'></div></td></tr></table>", true), 0.01);
	}

	public void testWhatStays() throws Exception {
		// A width had its margins already; auto and percentage margins count as 0; a percentage min-width as 0
		assertEquals(140, width(minCell(block("width:100pt;margin:0 20pt"))), 0.01);
		assertEquals(140, width(minCell(block("width:50pt;min-width:100pt;margin:0 20pt"))), 0.01);
		assertEquals(100, width(minCell(block("min-width:100pt;margin:0 auto"))), 0.01);
		assertEquals(100, width(minCell(block("min-width:100pt;margin:0 10%"))), 0.01);
		assertEquals(40, width(minCell(block("min-width:50%;margin:0 20pt"))), 0.01);
	}
}
