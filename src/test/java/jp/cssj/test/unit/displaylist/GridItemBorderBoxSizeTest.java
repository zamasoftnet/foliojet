package jp.cssj.test.unit.displaylist;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.TestCase;

/**
 * A grid item's height is on the box-sizing scale, a length as a percentage (2026-12-24). The border and padding
 * were left in a length: an item of height: 100pt; padding: 20pt; box-sizing: border-box was 140pt high and pushed
 * what followed the grid down by 40pt. An item that clips keeps its height, as a flex item does: it grew to its
 * content and the clip with it. The numbers are Chrome's, measured with the same documents in px.
 */
public class GridItemBorderBoxSizeTest extends TestCase {
	private static final Pattern FRAME = Pattern
			.compile("x=(-?[\\d.]+) y=(-?[\\d.]+) (?:AbsoluteRectFrame|BackgroundBorder)\\[w=([\\d.]+) h=([\\d.]+)\\]");

	private static final String HEAD = "<!DOCTYPE html><html><head><style>"
			+ "body{margin:0;font-size:10pt;line-height:0;width:360pt}"
			+ ".g{display:grid;grid-template-columns:60pt 40pt;align-items:start}"
			+ ".i{background:#f00}.o{background:#00f}.n{height:10pt;background:#f0f}"
			+ ".bb{box-sizing:border-box}"
			+ "</style></head>";

	/** A grid of a 60pt column holding the item under test and a 40pt column, and a block after the grid. */
	private static String grid(final String gridStyle, final String itemStyle, final String content,
			final String otherStyle) {
		return "<div class='g' style='" + gridStyle + "'><div class='i bb' style='" + itemStyle + "'>" + content
				+ "</div><div class='o' style='" + otherStyle + "'></div></div><div class='n'></div>";
	}

	private static String grid(final String itemStyle) {
		return grid("", itemStyle, "", "height:100pt");
	}

	/** x, y, width, height of the one frame of the given width (60pt: the item; 360pt: the block after the grid). */
	private static double[] frame(final String body, final double width) throws Exception {
		final String page = IsolationStackingTest.dump(HEAD + "<body>" + body + "</body></html>");
		double[] found = null;
		final Matcher m = FRAME.matcher(page);
		while (m.find()) {
			if (Math.abs(Double.parseDouble(m.group(3)) - width) > 0.01) {
				continue;
			}
			assertNull("more than one frame " + width + "pt wide: " + page, found);
			found = new double[] { Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
					Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)) };
		}
		assertNotNull(page, found);
		return found;
	}

	private static void assertItem(final String body, final double itemY, final double itemHeight,
			final double nextY) throws Exception {
		final double[] item = frame(body, 60);
		assertEquals("item y", itemY, item[1], 0.01);
		assertEquals("item height", itemHeight, item[3], 0.01);
		assertEquals("what follows the grid", nextY, frame(body, 360)[1], 0.01);
	}

	public void testHeightIncludesPaddingAndBorder() throws Exception {
		// 140pt before, and the next block at 140pt
		assertItem(grid("height:100pt;padding:20pt"), 0, 100, 100);
		assertItem(grid("height:100pt;padding:10pt 0 30pt"), 0, 100, 100);
		// 120pt before
		assertItem(grid("height:100pt;border:10pt solid #0cc"), 0, 100, 100);
		assertItem(grid("", "height:100pt;padding:20pt", "<p style='margin:0;height:30pt'></p>", "height:100pt"), 0, 100,
				100);
	}

	public void testAlignmentUsesTheBorderBox() throws Exception {
		// In a row of 160pt: the item was 140pt high and stood at 10pt and 20pt
		assertItem(grid("align-items:stretch", "height:100pt;padding:20pt", "", "height:160pt"), 0, 100, 160);
		assertItem(grid("align-items:stretch", "height:100pt;padding:20pt;align-self:center", "", "height:160pt"), 30,
				100, 160);
		assertItem(grid("align-items:stretch", "height:100pt;padding:20pt;align-self:end", "", "height:160pt"), 60, 100,
				160);
	}

	public void testSpanningItemAndSingleItem() throws Exception {
		// Two rows of 30pt and 70pt hold the 100pt item: the second row started at 70pt
		final String body = "<div class='g'><div class='i bb' style='height:100pt;padding:20pt;grid-row:span 2'></div>"
				+ "<div class='o' style='height:30pt'></div><div class='o' style='height:30pt'></div></div>"
				+ "<div class='n'></div>";
		assertEquals(100, frame(body, 60)[3], 0.01);
		assertEquals(100, frame(body, 360)[1], 0.01);
		// Alone in a grid of one column
		final String single = "<div style='display:grid;width:60pt'><div class='i bb' style='height:100pt;padding:20pt'>"
				+ "</div></div><div class='n'></div>";
		assertEquals(100, frame(single, 60)[3], 0.01);
		assertEquals(100, frame(single, 360)[1], 0.01);
	}

	public void testVerticalWriting() throws Exception {
		// The page axis is the width: 140pt before
		final String page = IsolationStackingTest.dump("<!DOCTYPE html><html><head><style>"
				+ "html{writing-mode:vertical-rl}body{margin:0;font-size:10pt;line-height:0;height:360pt}"
				+ "</style></head><body><div style='display:grid;grid-template-columns:60pt 40pt;align-items:start'>"
				+ "<div style='width:100pt;padding:20pt;box-sizing:border-box;background:#f00'></div>"
				+ "<div style='width:30pt;background:#00f'></div></div></body></html>");
		final Matcher m = FRAME.matcher(page);
		boolean found = false;
		while (m.find()) {
			if (Math.abs(Double.parseDouble(m.group(4)) - 60) < 0.01) {
				assertEquals(page, 100, Double.parseDouble(m.group(3)), 0.01);
				found = true;
			}
		}
		assertTrue(page, found);
	}

	public void testClippingItemKeepsItsHeight() throws Exception {
		final String tall = "<p style='margin:0;width:10pt;height:150pt;background:#ff0'></p>";
		// 150pt before, and the next block at 150pt
		assertItem(grid("", "height:100pt;overflow:hidden", tall, "height:100pt"), 0, 100, 100);
		assertItem(grid("", "height:100pt;overflow:clip", tall, "height:100pt"), 0, 100, 100);
	}

	public void testWhatStays() throws Exception {
		// content-box: the padding comes on top
		assertItem(grid("", "box-sizing:content-box;height:100pt;padding:20pt", "", "height:100pt"), 0, 140, 140);
		// Limits and percentages were on the box-sizing scale already
		assertItem(grid("min-height:100pt;padding:20pt"), 0, 100, 100);
		assertItem(grid("height:60pt;min-height:100pt;padding:20pt"), 0, 100, 100);
		assertItem(grid("height:150pt;max-height:100pt;padding:20pt"), 0, 100, 100);
		assertItem(grid("grid-template-rows:160pt", "height:50%;padding:20pt", "", "height:160pt"), 0, 80, 160);
		// An item that does not clip grows to its content (as a flex item does; Chrome keeps the 100pt and lets the
		// content overflow)
		assertItem(grid("", "height:100pt", "<p style='margin:0;width:10pt;height:150pt;background:#ff0'></p>",
				"height:100pt"), 0, 150, 150);
	}

	public void testFlexItemAlreadyDid() throws Exception {
		final String body = "<div style='display:flex;align-items:flex-start'>"
				+ "<div class='i bb' style='width:60pt;height:100pt;padding:20pt'></div>"
				+ "<div class='o' style='width:40pt;height:100pt'></div></div><div class='n'></div>";
		assertEquals(100, frame(body, 60)[3], 0.01);
		assertEquals(100, frame(body, 360)[1], 0.01);
	}
}
