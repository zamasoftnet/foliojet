package jp.cssj.test.unit.displaylist;

import junit.framework.TestCase;

/**
 * A percentage width of a shrink-to-fit box directly in a grid item (an inline-block, a float, an inline-flex or an
 * inline-grid) refers to the item's width in its column (2026-12-24). It referred to the nearest ancestor with a
 * specified width, the page when there is none: an inline-block of {@code width: 50%; margin: 0 20px} in a
 * min-content column of 40px was 265px wide and ran 240px out of the column. The numbers are Chrome's, measured with
 * the same shapes in px.
 *
 * <p>
 * The box under test is 20pt high; {@code <i>} is a word of 100pt.
 * </p>
 */
public class GridItemPercentageBasisTest extends TestCase {
	private static final String HEAD = "<!DOCTYPE html><html><head><style>@page{size:600pt 800pt;margin:20pt}"
			+ "body{margin:0;font-size:10pt;line-height:0}"
			+ "i{display:inline-block;width:100pt;height:7pt;background:#0a0}.c{height:20pt;background:#00f}"
			+ "</style></head><body>";

	private static final String WORD = "<i></i>";

	private static String grid(final String gridStyle, final String itemStyle, final String inner) {
		return "<div style='display:grid;justify-content:start;" + gridStyle + "'><div style='" + itemStyle + "'>"
				+ inner + "</div></div>";
	}

	private static String child(final String style) {
		return "<div class='c' style='" + style + "'></div>";
	}

	/** The line-axis and page-axis sizes of the 20pt box: its width, or its height when the grid is vertical. */
	private static void assertChildWidth(final String body, final double width) throws Exception {
		final String page = IntrinsicDumpSupport.pages(HEAD + body + "</body></html>").get(0);
		assertEquals(page, width, IntrinsicDumpSupport.frameOfHeight(page, 20)[2], 0.01);
	}

	public void testInlineBlockInEveryKindOfColumn() throws Exception {
		// Alone, the column is its margins: 40pt, and the box half of that: 20pt (was 265pt, half the page). The frame
		// of an inline-block is dumped with its margins: 20 + 40
		assertChildWidth(grid("grid-template-columns:min-content", "", child("display:inline-block;width:50%;margin:0 20pt")),
				60);
		// Beside a word of 100pt the column is 100pt
		for (final String column : new String[] { "min-content", "max-content", "auto", "fit-content(300pt)", "100pt" }) {
			assertChildWidth(grid("grid-template-columns:" + column, "", child("display:inline-block;width:50%") + WORD),
					50);
		}
		assertChildWidth(grid("grid-template-columns:1fr;width:200pt", "", child("display:inline-block;width:50%") + WORD),
				100);
	}

	public void testOtherShrinkToFitChildren() throws Exception {
		final String columns = "grid-template-columns:min-content";
		assertChildWidth(grid(columns, "", child("float:left;width:50%") + "<div style='clear:both'>" + WORD + "</div>"),
				50);
		assertChildWidth(grid(columns, "", child("display:inline-flex;width:50%") + WORD), 50);
		assertChildWidth(grid(columns, "", child("display:inline-grid;width:50%") + WORD), 50);
		assertChildWidth(grid(columns, "", child("display:inline-block;min-width:50%") + WORD), 50);
		assertChildWidth(grid(columns, "", child("display:inline-block;width:calc(10pt + 50%)") + WORD), 60);
		assertChildWidth(
				grid(columns, "", child("display:inline-block;box-sizing:border-box;width:50%;padding:0 5pt") + WORD), 50);
	}

	public void testItemFrameSpanAndDirection() throws Exception {
		final String box = child("display:inline-block;width:50%");
		// The item's content box, not its padding box
		assertChildWidth(grid("grid-template-columns:min-content", "padding:0 10pt", box + WORD), 50);
		assertChildWidth(grid("grid-template-columns:min-content;direction:rtl", "", box + WORD), 50);
		assertChildWidth(grid("grid-template-columns:60pt 60pt", "grid-column:span 2", box), 60);
		assertChildWidth(grid("grid-template-columns:200pt", "justify-self:start", box + WORD), 50);
	}

	public void testAlreadyRightShapesStay() throws Exception {
		final String columns = "grid-template-columns:min-content";
		// A block, and a box that is not directly in the item
		assertChildWidth(grid(columns, "", child("width:50%") + WORD), 50);
		assertChildWidth(grid(columns, "", "<div>" + child("display:inline-block;width:50%") + "</div>" + WORD), 50);
		// The item has a width of its own
		assertChildWidth(grid(columns, "width:80pt", child("display:inline-block;width:50%") + WORD), 40);
	}
}
